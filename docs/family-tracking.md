# Family tracking

How the phones of a family share their doses, and why it is built this way. To install the server, see [server/README.md](../server/README.md).

## Rules

- Alarms never depend on the Internet, the server or the family. Without a family, the app contacts nobody.
- No account, no password.
- Doses are health data. The server passes them on and cannot read them.
- A phone without news is shown as such, never as a missed dose.
- No Google service: the app stays usable on any Android phone, and nobody else learns when a dose is taken.

## Messages

Each phone publishes a single message: its doses from yesterday to a week ahead, its time zone, its name and its public key. A new message replaces the previous one. A phone back online sends its current state, so doses confirmed offline need no queue, and the server never holds a history.

A phone can be there only to follow the others: it has no dose and no alarm, and its message says so (`follows`). The others then show that, rather than an empty day.

A dose is missed when the person's own phone says so, an hour after the planned time. The other phones know the coming doses from the last message, so they check the server three minutes after each of those hours instead of polling all day. This works in Doze, without a push service.

## Keys

The app uses [Tink](https://developers.google.com/tink), with no algorithm of our own.

The keys stay in the private storage of the app, next to the doses they protect.

| Key | Made by | Used for |
| --- | --- | --- |
| Family key (AES-256-GCM) | the first phone | encrypting every message |
| Phone key (HPKE, X25519) | each phone | receiving a new family key |
| Invitation key (AES-256-GCM) | the inviting phone | encrypting the family key inside one invitation |

**Joining.** The QR code and the link hold the same thing: `https://server/join#invitation.key`. The server keeps the family key encrypted with the invitation key, until the invitation is used or expires. Browsers never send what follows `#`, so the server does not see the invitation key.

**Removing a phone.** The remaining phones get a new family key, encrypted for each of them, in the same request that cuts the access of the removed one. Both happen or neither does. Phones keep the last three family keys, to read those that are behind.

## Requests

Phones send `Authorization: Bearer <token>`. Bodies are JSON; `blob`, `state` and `payload` are encrypted.

| Request | Effect |
| --- | --- |
| `POST /v1/join` `{invite}` | uses an invitation; returns `{family, device, token, payload}` |
| `GET /v1/family` | returns `{generation, devices, keys}`: last message of each phone, and new keys for this one |
| `PUT /v1/state` `{generation, state}` | replaces this phone's message |
| `POST /v1/invites` `{payload, seconds}` | creates an invitation, for 24 hours at most; returns `{invite}` |
| `POST /v1/removals` `{generation, remove, keys}` | removes phones and hands out the new key |
| `DELETE /v1/self` | leaves the family |

`generation` counts the changes of family key. A phone that is behind gets `409` and reads the family again.

## Known limits

- The server knows how many phones a family has, their Internet addresses, and when they write.
- An invitation link opens a page served by the server. A server already under attack at that moment could change that page to steal the key. Use links from a server you trust.
- A stolen phone whose thief also controls the server could hand a false key to the others.

## Other ways considered

- **Firebase push messages.** Faster alerts, but a Google account for the server, closed code in the app, and Google learns the time of each message. Checking just after each dose gives an alert within minutes too.
- **A connection kept open.** Immediate, but drains the battery and needs a permanent notification.
- **Caddy in front of the server.** Common, but a second program to update. The server gets its own certificates, through the same port.
- **A queue of events.** Keeps more health data on the server, for longer, for the same result.
