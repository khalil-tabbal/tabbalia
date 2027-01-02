package main

import (
	"crypto/sha256"
	_ "embed"
	"encoding/base64"
	"encoding/json"
	"errors"
	"log"
	"net/http"
	"net/netip"
	"regexp"
	"strings"
	"time"
)

const (
	maxBody         = 64 << 10
	maxInviteLife   = 24 * time.Hour
	maxFailures     = 20
	failuresForgets = 10 * time.Minute
)

//go:embed join.html
var joinPage []byte

type api struct {
	store   *store
	limiter *limiter
	// behindProxy: the proxy gives the phone's address in X-Forwarded-For.
	behindProxy bool
}

func newAPI(s *store, behindProxy bool) *api {
	return &api{s, newLimiter(maxFailures, failuresForgets), behindProxy}
}

func (a *api) handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) { w.WriteHeader(http.StatusNoContent) })
	mux.HandleFunc("GET /join", showJoinPage())
	mux.HandleFunc("POST /v1/join", a.join)
	mux.HandleFunc("GET /v1/family", a.member(func(who identity, _ *http.Request) (any, error) {
		return a.store.family(who)
	}))
	mux.HandleFunc("PUT /v1/state", a.member(func(who identity, r *http.Request) (any, error) {
		var body struct {
			Generation int    `json:"generation"`
			State      string `json:"state"`
		}
		if err := read(r, &body); err != nil {
			return nil, err
		}
		if body.State == "" {
			return nil, errInvalid
		}
		return nil, a.store.publish(who, body.Generation, body.State)
	}))
	mux.HandleFunc("POST /v1/invites", a.member(func(who identity, r *http.Request) (any, error) {
		var body struct {
			Payload string `json:"payload"`
			Seconds int64  `json:"seconds"`
		}
		if err := read(r, &body); err != nil {
			return nil, err
		}
		if body.Payload == "" || body.Seconds < 1 || body.Seconds > int64(maxInviteLife/time.Second) {
			return nil, errInvalid
		}
		code, err := a.store.invite(who.family, body.Payload, time.Duration(body.Seconds)*time.Second)
		return map[string]string{"invite": code}, err
	}))
	mux.HandleFunc("POST /v1/removals", a.member(func(who identity, r *http.Request) (any, error) {
		var body struct {
			Generation int               `json:"generation"`
			Remove     []string          `json:"remove"`
			Keys       map[string]string `json:"keys"`
		}
		if err := read(r, &body); err != nil {
			return nil, err
		}
		if len(body.Remove) == 0 {
			return nil, errInvalid
		}
		return nil, a.store.remove(who, body.Generation, body.Remove, body.Keys)
	}))
	mux.HandleFunc("DELETE /v1/self", a.member(func(who identity, _ *http.Request) (any, error) {
		return nil, a.store.leave(who)
	}))
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Strict-Transport-Security", "max-age=31536000")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Cache-Control", "no-store")
		r.Body = http.MaxBytesReader(w, r.Body, maxBody)
		mux.ServeHTTP(w, r)
	})
}

// join is where a stranger could try codes: too many refusals close it for a while.
func (a *api) join(w http.ResponseWriter, r *http.Request) {
	if a.limiter.blocked(a.address(r)) {
		tooMany(w)
		return
	}
	var body struct {
		Invite string `json:"invite"`
	}
	if err := read(r, &body); err != nil {
		a.answer(w, r, nil, err)
		return
	}
	result, err := a.store.join(body.Invite)
	a.answer(w, r, result, err)
}

// member only runs the action for a phone that belongs to a family. Such a phone is never
// blocked, even if a stranger tries tokens from the same address.
func (a *api) member(action func(identity, *http.Request) (any, error)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		token, _ := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
		who, err := a.store.authenticate(token)
		if err != nil {
			a.answer(w, r, nil, err)
			return
		}
		result, err := action(who, r)
		a.answer(w, r, result, err)
	}
}

func tooMany(w http.ResponseWriter) {
	w.Header().Set("Retry-After", "600")
	w.WriteHeader(http.StatusTooManyRequests)
}

func (a *api) answer(w http.ResponseWriter, r *http.Request, result any, err error) {
	switch {
	case err == nil && result == nil:
		w.WriteHeader(http.StatusNoContent)
	case err == nil:
		w.Header().Set("Content-Type", "application/json")
		json.NewEncoder(w).Encode(result)
	case errors.Is(err, errUnknown):
		address := a.address(r)
		if a.limiter.blocked(address) {
			tooMany(w)
			return
		}
		a.limiter.fail(address)
		w.WriteHeader(http.StatusUnauthorized)
	case errors.Is(err, errInvalid):
		w.WriteHeader(http.StatusBadRequest)
	case errors.Is(err, errOutdated):
		w.WriteHeader(http.StatusConflict)
	case errors.Is(err, errFull):
		w.WriteHeader(http.StatusForbidden)
	default:
		log.Printf("%s %s: %v", r.Method, r.URL.Path, err)
		w.WriteHeader(http.StatusInternalServerError)
	}
}

func (a *api) address(r *http.Request) netip.Addr {
	if a.behindProxy {
		// Only the last address was written by our proxy: anyone can invent the others.
		all := strings.Split(strings.Join(r.Header.Values("X-Forwarded-For"), ","), ",")
		if address, err := netip.ParseAddr(strings.TrimSpace(all[len(all)-1])); err == nil {
			return address
		}
	}
	direct, _ := netip.ParseAddrPort(r.RemoteAddr)
	return direct.Addr()
}

var errInvalid = errors.New("invalid request")

func read(r *http.Request, body any) error {
	if err := json.NewDecoder(r.Body).Decode(body); err != nil {
		return errInvalid
	}
	return nil
}

var inlineCode = regexp.MustCompile(`(?s)<(script|style)>(.*?)</`)

// showJoinPage serves the page behind an invitation link. Only its own code may run there, and
// what follows "#" in the link holds the key: browsers never send it.
func showJoinPage() http.HandlerFunc {
	policy := "default-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
	for _, match := range inlineCode.FindAllSubmatch(joinPage, -1) {
		sum := sha256.Sum256(match[2])
		policy += "; " + string(match[1]) + "-src 'sha256-" + base64.StdEncoding.EncodeToString(sum[:]) + "'"
	}
	return func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Content-Security-Policy", policy)
		w.Header().Set("Referrer-Policy", "no-referrer")
		w.Write(joinPage)
	}
}
