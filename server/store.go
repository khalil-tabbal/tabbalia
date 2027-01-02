package main

import (
	"crypto/rand"
	"crypto/sha256"
	"database/sql"
	"encoding/base64"
	"errors"
	"fmt"
	"net/url"
	"time"

	_ "modernc.org/sqlite"
)

var (
	errUnknown  = errors.New("unknown or expired")
	errOutdated = errors.New("the family changed: read it again")
	errFull     = errors.New("too many phones or invitations")
)

const (
	maxDevices = 10
	maxInvites = 5
	// A phone away from the Internet for longer shows "no news": its old data is useless.
	stateLifetime = 30 * 24 * time.Hour
	// A phone that joined sends its data at once. One that never does is not a real member.
	silentLifetime = 24 * time.Hour
)

const schema = `
CREATE TABLE IF NOT EXISTS family (id TEXT PRIMARY KEY, generation INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS device (
	id TEXT PRIMARY KEY,
	family TEXT NOT NULL REFERENCES family(id) ON DELETE CASCADE,
	token BLOB NOT NULL UNIQUE,
	joined INTEGER NOT NULL,
	state TEXT,
	updated INTEGER NOT NULL -- 0 until the phone publishes
);
CREATE TABLE IF NOT EXISTS invite (
	code BLOB PRIMARY KEY,
	family TEXT REFERENCES family(id) ON DELETE CASCADE,
	payload TEXT NOT NULL,
	expires INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS rekey (
	device TEXT NOT NULL REFERENCES device(id) ON DELETE CASCADE,
	generation INTEGER NOT NULL,
	blob TEXT NOT NULL,
	PRIMARY KEY (device, generation)
);`

// store keeps who belongs to which family, and the last encrypted message of each phone.
type store struct {
	db  *sql.DB
	now func() time.Time
}

// identity is a phone whose token was accepted.
type identity struct{ device, family string }

type joined struct {
	Family  string `json:"family"`
	Device  string `json:"device"`
	Token   string `json:"token"`
	Payload string `json:"payload"`
}

type member struct {
	ID      string  `json:"id"`
	State   *string `json:"state"`
	Joined  int64   `json:"joined"`
	Updated int64   `json:"updated"`
}

type rekey struct {
	Generation int    `json:"generation"`
	Blob       string `json:"blob"`
}

type family struct {
	Generation int      `json:"generation"`
	Devices    []member `json:"devices"`
	Keys       []rekey  `json:"keys"`
}

func openStore(path string) (*store, error) {
	// secure_delete: erased data is overwritten, not just forgotten.
	source := url.URL{Scheme: "file", Opaque: path, RawQuery: "_txlock=immediate&_pragma=busy_timeout(5000)" +
		"&_pragma=foreign_keys(1)&_pragma=journal_mode(DELETE)&_pragma=secure_delete(1)"}
	db, err := sql.Open("sqlite", source.String())
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(1)
	if _, err := db.Exec(schema); err != nil {
		db.Close()
		return nil, fmt.Errorf("open %s: %w", path, err)
	}
	return &store{db, time.Now}, nil
}

// inTx runs fn in a transaction: all its changes are kept, or none.
func (s *store) inTx(fn func(*sql.Tx) error) error {
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if err := fn(tx); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *store) authenticate(token string) (identity, error) {
	var who identity
	err := s.db.QueryRow("SELECT id, family FROM device WHERE token = ?", digest(token)).Scan(&who.device, &who.family)
	if errors.Is(err, sql.ErrNoRows) {
		return who, errUnknown
	}
	return who, err
}

// invite creates a single-use code. An empty family means that the code creates a new one.
func (s *store) invite(familyID, payload string, lifetime time.Duration) (string, error) {
	code := secret()
	err := s.inTx(func(tx *sql.Tx) error {
		if familyID != "" {
			var open int
			if err := tx.QueryRow("SELECT count(*) FROM invite WHERE family = ? AND expires > ?", familyID, s.now().Unix()).Scan(&open); err != nil {
				return err
			}
			if open >= maxInvites {
				return errFull
			}
		}
		_, err := tx.Exec("INSERT INTO invite VALUES (?, ?, ?, ?)", digest(code),
			sql.NullString{String: familyID, Valid: familyID != ""}, payload, s.now().Add(lifetime).Unix())
		return err
	})
	return code, err
}

// join consumes an invitation: a second phone using the same one is refused.
func (s *store) join(code string) (joined, error) {
	result := joined{Device: identifier(), Token: secret()}
	err := s.inTx(func(tx *sql.Tx) error {
		var familyID sql.NullString
		err := tx.QueryRow("DELETE FROM invite WHERE code = ? AND expires > ? RETURNING family, payload", digest(code), s.now().Unix()).
			Scan(&familyID, &result.Payload)
		if errors.Is(err, sql.ErrNoRows) {
			return errUnknown
		} else if err != nil {
			return err
		}
		if result.Family = familyID.String; !familyID.Valid {
			result.Family = identifier()
			if _, err := tx.Exec("INSERT INTO family VALUES (?, 1)", result.Family); err != nil {
				return err
			}
		}
		var devices int
		if err := tx.QueryRow("SELECT count(*) FROM device WHERE family = ?", result.Family).Scan(&devices); err != nil {
			return err
		}
		if devices >= maxDevices {
			return errFull
		}
		_, err = tx.Exec("INSERT INTO device VALUES (?, ?, ?, ?, NULL, 0)", result.Device, result.Family, digest(result.Token), s.now().Unix())
		return err
	})
	return result, err
}

func (s *store) family(who identity) (family, error) {
	result := family{Devices: []member{}, Keys: []rekey{}}
	err := s.inTx(func(tx *sql.Tx) error {
		if err := tx.QueryRow("SELECT generation FROM family WHERE id = ?", who.family).Scan(&result.Generation); err != nil {
			return err
		}
		rows, err := tx.Query("SELECT id, state, joined, updated FROM device WHERE family = ? ORDER BY joined, id", who.family)
		if err != nil {
			return err
		}
		defer rows.Close()
		for rows.Next() {
			var m member
			if err := rows.Scan(&m.ID, &m.State, &m.Joined, &m.Updated); err != nil {
				return err
			}
			result.Devices = append(result.Devices, m)
		}
		if err := rows.Err(); err != nil {
			return err
		}
		keys, err := tx.Query("SELECT generation, blob FROM rekey WHERE device = ? ORDER BY generation", who.device)
		if err != nil {
			return err
		}
		defer keys.Close()
		for keys.Next() {
			var k rekey
			if err := keys.Scan(&k.Generation, &k.Blob); err != nil {
				return err
			}
			result.Keys = append(result.Keys, k)
		}
		return keys.Err()
	})
	return result, err
}

// publish replaces the phone's last message. Sent with the current generation, it also proves
// that the phone has its keys: the server forgets them.
func (s *store) publish(who identity, generation int, state string) error {
	return s.inTx(func(tx *sql.Tx) error {
		if err := checkGeneration(tx, who.family, generation); err != nil {
			return err
		}
		if _, err := tx.Exec("DELETE FROM rekey WHERE device = ?", who.device); err != nil {
			return err
		}
		_, err := tx.Exec("UPDATE device SET state = ?, updated = ? WHERE id = ?", state, s.now().Unix(), who.device)
		return err
	})
}

// remove cuts the access of some phones and hands the new key to all the others, or does nothing.
// Open invitations carry the old key: they are cancelled.
func (s *store) remove(who identity, generation int, removed []string, keys map[string]string) error {
	return s.inTx(func(tx *sql.Tx) error {
		if err := checkGeneration(tx, who.family, generation); err != nil {
			return err
		}
		for _, id := range removed {
			result, err := tx.Exec("DELETE FROM device WHERE id = ? AND family = ? AND id != ?", id, who.family, who.device)
			if err != nil {
				return err
			}
			if n, err := result.RowsAffected(); err != nil || n != 1 {
				return errors.Join(errOutdated, err)
			}
		}
		for id, blob := range keys {
			result, err := tx.Exec("INSERT INTO rekey SELECT id, ?, ? FROM device WHERE id = ? AND family = ?", generation+1, blob, id, who.family)
			if err != nil {
				return err
			}
			if n, err := result.RowsAffected(); err != nil || n != 1 {
				return errors.Join(errOutdated, err)
			}
		}
		// A phone that joined in the meantime would be left without the new key.
		var remaining int
		if err := tx.QueryRow("SELECT count(*) FROM device WHERE family = ?", who.family).Scan(&remaining); err != nil {
			return err
		}
		if remaining != len(keys) {
			return errOutdated
		}
		if _, err := tx.Exec("DELETE FROM invite WHERE family = ?", who.family); err != nil {
			return err
		}
		_, err := tx.Exec("UPDATE family SET generation = generation + 1 WHERE id = ?", who.family)
		return err
	})
}

func (s *store) leave(who identity) error {
	return s.inTx(func(tx *sql.Tx) error {
		if _, err := tx.Exec("DELETE FROM device WHERE id = ?", who.device); err != nil {
			return err
		}
		return deleteEmptyFamilies(tx)
	})
}

// clean erases what no longer serves.
func (s *store) clean() error {
	now := s.now()
	return s.inTx(func(tx *sql.Tx) error {
		if _, err := tx.Exec("DELETE FROM invite WHERE expires <= ?", now.Unix()); err != nil {
			return err
		}
		if _, err := tx.Exec("UPDATE device SET state = NULL WHERE updated < ?", now.Add(-stateLifetime).Unix()); err != nil {
			return err
		}
		if _, err := tx.Exec("DELETE FROM device WHERE updated = 0 AND joined < ?", now.Add(-silentLifetime).Unix()); err != nil {
			return err
		}
		return deleteEmptyFamilies(tx)
	})
}

func deleteEmptyFamilies(tx *sql.Tx) error {
	_, err := tx.Exec("DELETE FROM family WHERE id NOT IN (SELECT family FROM device)")
	return err
}

func checkGeneration(tx *sql.Tx, familyID string, generation int) error {
	var current int
	if err := tx.QueryRow("SELECT generation FROM family WHERE id = ?", familyID).Scan(&current); err != nil {
		return err
	}
	if current != generation {
		return errOutdated
	}
	return nil
}

// secret cannot be guessed: 256 random bits.
func secret() string { return random(32) }

func identifier() string { return random(12) }

func random(size int) string {
	bytes := make([]byte, size)
	rand.Read(bytes) // never fails: crypto/rand stops the program instead
	return base64.RawURLEncoding.EncodeToString(bytes)
}

// digest is all the server keeps of a secret: a stolen database opens nothing.
func digest(secret string) []byte {
	sum := sha256.Sum256([]byte(secret))
	return sum[:]
}
