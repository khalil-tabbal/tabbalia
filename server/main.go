// Tabbalia server: passes encrypted messages between the phones of a family.
// It cannot read them. See README.md.
package main

import (
	"context"
	"crypto/tls"
	"errors"
	"fmt"
	"io"
	"log"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"

	"golang.org/x/crypto/acme"
	"golang.org/x/crypto/acme/autocert"
	"rsc.io/qr"
)

const newFamilyLife = time.Hour

type config struct {
	data, domain string
	behindProxy  bool
}

func main() {
	log.SetFlags(0)
	c := config{os.Getenv("TABBALIA_DATA"), os.Getenv("TABBALIA_DOMAIN"), os.Getenv("TABBALIA_BEHIND_PROXY") == "true"}
	if c.data == "" {
		c.data = "/data"
	}
	command := "serve"
	if len(os.Args) > 1 {
		command = os.Args[1]
	}
	if err := run(c, command, os.Stdin, os.Stdout); err != nil {
		log.Fatal(err)
	}
}

func run(c config, command string, in io.Reader, out io.Writer) error {
	switch command {
	case "serve":
		return serve(c)
	case "new-family":
		return newFamily(c, out)
	case "backup":
		return backup(c, out)
	case "restore":
		return restore(c, in)
	default:
		return fmt.Errorf("unknown command %q: use serve, new-family, backup or restore", command)
	}
}

func (c config) database() string { return filepath.Join(c.data, "tabbalia.db") }

func serve(c config) error {
	if c.domain == "" {
		return errors.New("TABBALIA_DOMAIN is missing: give the name of this server, such as tabbalia.example.org")
	}
	s, err := openStore(c.database())
	if err != nil {
		return err
	}
	defer s.db.Close()
	a := newAPI(s, c.behindProxy)
	server := &http.Server{
		Handler:           a.handler(),
		ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout:       20 * time.Second,
		WriteTimeout:      20 * time.Second,
		IdleTimeout:       time.Minute,
		MaxHeaderBytes:    16 << 10,
		// Scanners cause errors all day: they would hide the real ones.
		ErrorLog: log.New(io.Discard, "", 0),
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	go func() {
		for {
			if err := s.clean(); err != nil {
				log.Printf("cleaning: %v", err)
			}
			a.limiter.clean()
			select {
			case <-ctx.Done():
				return
			case <-time.After(time.Hour):
			}
		}
	}()
	stopped := make(chan error, 1)
	go func() {
		<-ctx.Done()
		grace, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		stopped <- server.Shutdown(grace)
	}()

	if c.behindProxy {
		log.Printf("Ready for https://%s, behind a proxy", c.domain)
		server.Addr = ":8080"
		err = server.ListenAndServe()
	} else {
		log.Printf("Ready on https://%s", c.domain)
		server.Addr = ":8443"
		server.TLSConfig = certificates(c)
		err = server.ListenAndServeTLS("", "")
	}
	if !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return <-stopped
}

// certificates come from Let's Encrypt and renew by themselves, through the same port as the phones.
func certificates(c config) *tls.Config {
	manager := &autocert.Manager{
		Prompt:     autocert.AcceptTOS,
		HostPolicy: autocert.HostWhitelist(c.domain),
		Cache:      autocert.DirCache(filepath.Join(c.data, "certificates")),
	}
	return &tls.Config{
		GetCertificate: func(hello *tls.ClientHelloInfo) (*tls.Certificate, error) {
			certificate, err := manager.GetCertificate(hello)
			if err != nil && hello.ServerName == c.domain {
				log.Printf("certificate: %v", err)
			}
			return certificate, err
		},
		NextProtos: []string{"h2", "http/1.1", acme.ALPNProto},
		MinVersion: tls.VersionTLS12,
	}
}

// newFamily is the only way to start a family: strangers cannot use this server.
func newFamily(c config, out io.Writer) error {
	if c.domain == "" {
		return errors.New("TABBALIA_DOMAIN is missing")
	}
	s, err := openStore(c.database())
	if err != nil {
		return err
	}
	defer s.db.Close()
	code, err := s.invite("", "", newFamilyLife)
	if err != nil {
		return err
	}
	link := "https://" + c.domain + "/join#" + code
	image, err := qr.Encode(link, qr.L)
	if err != nil {
		return err
	}
	_, err = fmt.Fprintf(out, "%s\nScan this code with the first phone, or open this link on it.\nIt works once, within an hour.\n\n%s\n", draw(image), link)
	return err
}

// draw prints two rows per line, dark on light whatever the colours of the terminal.
func draw(code *qr.Code) string {
	var text strings.Builder
	for y := -4; y < code.Size+4; y += 2 {
		text.WriteString("\x1b[30;107m")
		for x := -4; x < code.Size+4; x++ {
			switch top, bottom := code.Black(x, y), code.Black(x, y+1); {
			case top && bottom:
				text.WriteString("█")
			case top:
				text.WriteString("▀")
			case bottom:
				text.WriteString("▄")
			default:
				text.WriteString(" ")
			}
		}
		text.WriteString("\x1b[0m\n")
	}
	return text.String()
}

// backup copies the database safely, even while the server runs.
func backup(c config, out io.Writer) error {
	s, err := openStore(c.database())
	if err != nil {
		return err
	}
	defer s.db.Close()
	copied := c.database() + ".backup"
	defer os.Remove(copied)
	os.Remove(copied)
	if _, err := s.db.Exec("VACUUM INTO ?", copied); err != nil {
		return err
	}
	file, err := os.Open(copied)
	if err != nil {
		return err
	}
	defer file.Close()
	_, err = io.Copy(out, file)
	return err
}

// restore replaces the database, once the received file is known to be a good one.
func restore(c config, in io.Reader) error {
	received := c.database() + ".restore"
	defer os.Remove(received)
	file, err := os.OpenFile(received, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600)
	if err != nil {
		return err
	}
	size, err := io.Copy(file, in)
	if err = errors.Join(err, file.Sync(), file.Close()); err != nil {
		return err
	}
	if size == 0 {
		return errors.New("the backup is empty: nothing was changed")
	}
	s, err := openStore(received)
	if err != nil {
		return fmt.Errorf("this is not a backup, nothing was changed: %w", err)
	}
	var check string
	err = errors.Join(s.db.QueryRow("PRAGMA integrity_check").Scan(&check), s.db.Close())
	if err != nil {
		return fmt.Errorf("the backup cannot be read, nothing was changed: %w", err)
	}
	if check != "ok" {
		return fmt.Errorf("the backup is damaged, nothing was changed: %s", check)
	}
	return os.Rename(received, c.database())
}
