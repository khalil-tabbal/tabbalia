package main

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"testing"
	"time"
)

// world is a running server whose clock the test controls.
type world struct {
	*testing.T
	store *store
	api   *api
	clock time.Time
	// address is where the requests come from.
	address string
}

func newWorld(t *testing.T) *world {
	s, err := openStore(filepath.Join(t.TempDir(), "tabbalia.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { s.db.Close() })
	w := &world{T: t, store: s, api: newAPI(s, false), clock: time.Unix(1_800_000_000, 0), address: "203.0.113.7:4000"}
	s.now = func() time.Time { return w.clock }
	w.api.limiter.now = s.now
	return w
}

// call sends a request and checks the status. The answer goes into out when given.
func (w *world) call(want int, method, path, token string, body, out any) {
	w.Helper()
	content, _ := json.Marshal(body)
	request := httptest.NewRequest(method, path, bytes.NewReader(content))
	request.RemoteAddr = w.address
	if token != "" {
		request.Header.Set("Authorization", "Bearer "+token)
	}
	response := httptest.NewRecorder()
	w.api.handler().ServeHTTP(response, request)
	if response.Code != want {
		w.Fatalf("%s %s: got %d, want %d", method, path, response.Code, want)
	}
	if out != nil {
		if err := json.Unmarshal(response.Body.Bytes(), out); err != nil {
			w.Fatal(err)
		}
	}
}

type object map[string]any

func (w *world) join(code string) joined {
	w.Helper()
	var phone joined
	w.call(200, "POST", "/v1/join", "", object{"invite": code}, &phone)
	return phone
}

func (w *world) newFamily() joined {
	w.Helper()
	code, err := w.store.invite("", "", time.Hour)
	if err != nil {
		w.Fatal(err)
	}
	return w.join(code)
}

func (w *world) inviteFrom(phone joined, seconds int) string {
	w.Helper()
	var answer struct{ Invite string }
	w.call(200, "POST", "/v1/invites", phone.Token, object{"payload": "sealed", "seconds": seconds}, &answer)
	return answer.Invite
}

func (w *world) publish(want int, phone joined, generation int, state string) {
	w.Helper()
	w.call(want, "PUT", "/v1/state", phone.Token, object{"generation": generation, "state": state}, nil)
}

func (w *world) family(phone joined) family {
	w.Helper()
	var f family
	w.call(200, "GET", "/v1/family", phone.Token, nil, &f)
	return f
}

func TestPhonesOfAFamilySeeEachOther(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	second := w.join(w.inviteFrom(first, 600))
	if second.Payload != "sealed" || second.Family != first.Family {
		t.Fatalf("unexpected answer: %+v", second)
	}
	w.publish(204, first, 1, "a1")
	w.publish(204, second, 1, "b1")
	w.publish(204, second, 1, "b2")
	devices := w.family(first).Devices
	if len(devices) != 2 || *devices[0].State+*devices[1].State != "a1b2" && *devices[1].State+*devices[0].State != "a1b2" {
		t.Fatalf("only the last message of each phone should remain: %+v", devices)
	}
}

func TestFamiliesAreSeparate(t *testing.T) {
	w := newWorld(t)
	ours, theirs := w.newFamily(), w.newFamily()
	w.publish(204, ours, 1, "ours")
	if f := w.family(theirs); len(f.Devices) != 1 || f.Devices[0].ID != theirs.Device {
		t.Fatalf("another family is visible: %+v", f)
	}
	w.call(409, "POST", "/v1/removals", theirs.Token,
		object{"generation": 1, "remove": []string{ours.Device}, "keys": object{theirs.Device: "k"}}, nil)
	w.call(409, "POST", "/v1/removals", theirs.Token,
		object{"generation": 1, "remove": []string{theirs.Device}, "keys": object{ours.Device: "k"}}, nil)
	if f := w.family(ours); len(f.Devices) != 1 || len(f.Keys) != 0 || f.Generation != 1 {
		t.Fatalf("another family changed ours: %+v", f)
	}
}

func TestAnInvitationWorksOnceAndExpires(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	code := w.inviteFrom(first, 600)
	w.join(code)
	w.call(401, "POST", "/v1/join", "", object{"invite": code}, nil)

	late := w.inviteFrom(first, 600)
	w.clock = w.clock.Add(10 * time.Minute)
	w.call(401, "POST", "/v1/join", "", object{"invite": late}, nil)

	w.call(400, "POST", "/v1/invites", first.Token, object{"payload": "p", "seconds": 86401}, nil)
	w.call(400, "POST", "/v1/invites", first.Token, object{"payload": "p", "seconds": 0}, nil)
}

func TestARemovedPhoneLosesAccessAtOnce(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	lost, other := w.join(w.inviteFrom(first, 600)), w.join(w.inviteFrom(first, 600))
	w.publish(204, lost, 1, "secret")
	open := w.inviteFrom(first, 600)
	removal := object{"generation": 1, "remove": []string{lost.Device}, "keys": object{first.Device: "k1", other.Device: "k2"}}
	w.call(204, "POST", "/v1/removals", first.Token, removal, nil)

	w.call(401, "GET", "/v1/family", lost.Token, nil, nil)
	w.call(401, "PUT", "/v1/state", lost.Token, object{"generation": 1, "state": "x"}, nil)
	w.call(401, "POST", "/v1/join", "", object{"invite": open}, nil)
	// The same request twice, as two phones could send it.
	w.call(409, "POST", "/v1/removals", other.Token, removal, nil)

	// The others get the new key, once, and can no longer publish with the old one.
	w.publish(409, other, 1, "old")
	f := w.family(other)
	if f.Generation != 2 || len(f.Devices) != 2 || len(f.Keys) != 1 || f.Keys[0] != (rekey{2, "k2"}) {
		t.Fatalf("unexpected family: %+v", f)
	}
	w.publish(204, other, 2, "new")
	if keys := w.family(other).Keys; len(keys) != 0 {
		t.Fatalf("the server kept used keys: %+v", keys)
	}
}

func TestNoPhoneIsLeftWithoutTheNewKey(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	lost := w.join(w.inviteFrom(first, 600))
	w.join(w.inviteFrom(first, 600)) // just joined, unknown to the first phone
	w.call(409, "POST", "/v1/removals", first.Token,
		object{"generation": 1, "remove": []string{lost.Device}, "keys": object{first.Device: "k"}}, nil)
	w.call(200, "GET", "/v1/family", lost.Token, nil, nil)
}

func TestAPhoneAwayDuringTwoRemovalsGetsBothKeys(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	away := w.join(w.inviteFrom(first, 600))
	for generation := 1; generation <= 2; generation++ {
		lost := w.join(w.inviteFrom(first, 600))
		w.call(204, "POST", "/v1/removals", first.Token, object{"generation": generation, "remove": []string{lost.Device},
			"keys": object{first.Device: "k", away.Device: "k"}}, nil)
	}
	if keys := w.family(away).Keys; len(keys) != 2 || keys[0].Generation != 2 || keys[1].Generation != 3 {
		t.Fatalf("unexpected keys: %+v", keys)
	}
}

func TestLeaving(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	second := w.join(w.inviteFrom(first, 600))
	w.call(204, "DELETE", "/v1/self", second.Token, nil, nil)
	w.call(401, "GET", "/v1/family", second.Token, nil, nil)
	w.call(204, "DELETE", "/v1/self", first.Token, nil, nil)
	w.counts("family", 0)
}

func (w *world) counts(table string, want int) {
	w.Helper()
	var n int
	if err := w.store.db.QueryRow("SELECT count(*) FROM " + table).Scan(&n); err != nil || n != want {
		w.Fatalf("%s: %d rows, want %d (%v)", table, n, want, err)
	}
}

func TestUselessDataIsErased(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	w.publish(204, first, 1, "old")
	w.join(w.inviteFrom(first, 600)) // never publishes
	w.inviteFrom(first, 600)

	w.clock = w.clock.Add(25 * time.Hour)
	if err := w.store.clean(); err != nil {
		t.Fatal(err)
	}
	w.counts("device", 1)
	w.counts("invite", 0)
	if w.family(first).Devices[0].State == nil {
		t.Fatal("recent data was erased")
	}

	w.clock = w.clock.Add(stateLifetime)
	if err := w.store.clean(); err != nil {
		t.Fatal(err)
	}
	if f := w.family(first); len(f.Devices) != 1 || f.Devices[0].State != nil {
		t.Fatalf("a quiet phone stays in the family, without its old data: %+v", f)
	}
}

func TestLimits(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	for range maxInvites {
		w.inviteFrom(first, 600)
	}
	w.call(403, "POST", "/v1/invites", first.Token, object{"payload": "p", "seconds": 600}, nil)
	w.publish(400, first, 1, strings.Repeat("x", maxBody))
	w.publish(400, first, 1, "")
}

func TestRefusedRequestsAreLimited(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	w.address = "[2001:db8::1]:4000"
	for range maxFailures / 2 {
		w.call(401, "GET", "/v1/family", "guess", nil, nil)
		w.call(401, "POST", "/v1/join", "", object{"invite": "guess"}, nil)
	}
	code := w.inviteFrom(first, 3600)
	w.address = "[2001:db8::2]:4000"
	w.call(429, "GET", "/v1/family", "guess", nil, nil)
	w.call(429, "POST", "/v1/join", "", object{"invite": code}, nil)
	w.family(first) // a member is never locked out
	w.clock = w.clock.Add(failuresForgets)
	w.join(code)
	w.api.limiter.clean()
	if len(w.api.limiter.failures) != 0 {
		t.Fatal("old failures are kept")
	}
}

func TestTheProxyAddressCannotBeForged(t *testing.T) {
	a := &api{behindProxy: true}
	r := httptest.NewRequest("GET", "/", nil)
	r.Header.Add("X-Forwarded-For", "1.2.3.4")
	r.Header.Add("X-Forwarded-For", "5.6.7.8, 203.0.113.9")
	if got := a.address(r); got != netip.MustParseAddr("203.0.113.9") {
		t.Fatalf("got %s", got)
	}
	a.behindProxy = false
	if got := a.address(r); got != netip.MustParseAddr("192.0.2.1") {
		t.Fatalf("without a proxy, the header must be ignored: got %s", got)
	}
}

func TestSecretsAreNotStored(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	code := w.inviteFrom(first, 600)
	var copied bytes.Buffer
	c := config{data: filepath.Dir(w.databasePath())}
	if err := backup(c, &copied); err != nil {
		t.Fatal(err)
	}
	if bytes.Contains(copied.Bytes(), []byte(first.Token)) || bytes.Contains(copied.Bytes(), []byte(code)) {
		t.Fatal("the database contains a secret")
	}
}

func (w *world) databasePath() (path string) {
	w.Helper()
	if err := w.store.db.QueryRow("SELECT file FROM pragma_database_list WHERE name = 'main'").Scan(&path); err != nil {
		w.Fatal(err)
	}
	return path
}

func TestBackupAndRestore(t *testing.T) {
	w := newWorld(t)
	first := w.newFamily()
	w.publish(204, first, 1, "saved")
	var copied bytes.Buffer
	if err := run(config{data: filepath.Dir(w.databasePath())}, "backup", nil, &copied); err != nil {
		t.Fatal(err)
	}

	c := config{data: t.TempDir()}
	for _, bad := range []string{"", "not a database, but long enough to be read as one" + strings.Repeat(".", 2000)} {
		if err := run(c, "restore", strings.NewReader(bad), nil); err == nil {
			t.Fatal("a bad backup was accepted")
		}
	}
	if err := run(c, "restore", &copied, nil); err != nil {
		t.Fatal(err)
	}
	files, _ := os.ReadDir(c.data)
	if len(files) != 1 {
		t.Fatalf("leftover files: %v", files)
	}
	s, err := openStore(c.database())
	if err != nil {
		t.Fatal(err)
	}
	defer s.db.Close()
	who, err := s.authenticate(first.Token)
	if err != nil {
		t.Fatal(err)
	}
	if f, err := s.family(who); err != nil || *f.Devices[0].State != "saved" {
		t.Fatalf("lost data: %+v %v", f, err)
	}
}

func TestNewFamilyPrintsAWorkingLink(t *testing.T) {
	c := config{data: t.TempDir(), domain: "tabbalia.example.org"}
	var out bytes.Buffer
	if err := run(c, "new-family", nil, &out); err != nil {
		t.Fatal(err)
	}
	link := regexp.MustCompile(`https://tabbalia\.example\.org/join#([\w-]{43})\n`).FindStringSubmatch(out.String())
	if link == nil {
		t.Fatalf("no link in %q", out.String())
	}
	s, err := openStore(c.database())
	if err != nil {
		t.Fatal(err)
	}
	defer s.db.Close()
	if _, err := s.join(link[1]); err != nil {
		t.Fatal(err)
	}
}

func TestTheJoinPageOnlyRunsItsOwnCode(t *testing.T) {
	w := newWorld(t)
	response := httptest.NewRecorder()
	w.api.handler().ServeHTTP(response, httptest.NewRequest(http.MethodGet, "/join", nil))
	policy := response.Header().Get("Content-Security-Policy")
	if response.Code != 200 || !strings.Contains(policy, "script-src 'sha256-") || !strings.Contains(policy, "style-src 'sha256-") {
		t.Fatalf("%d %q", response.Code, policy)
	}
}
