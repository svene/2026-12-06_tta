# Who hears a push: use cases, axes and audiences

Analysis for wayfinder ticket [#38 Push to the page that asked](https://github.com/svene/2026-12-06_tta/issues/38) (map [Server push](https://github.com/svene/2026-12-06_tta/issues/22)). It collects what the grilling of 2026-12-13 found so far and the web research done during it. Terms follow [GLOSSARY.md](../GLOSSARY.md); words in *italics* are candidate terms, not yet in the glossary.

Status: grilling done on 2026-12-13. Decisions are marked **decided**; section 3 is decided by Q5/Q8.

## 1. How the question widened

#38 asked how only the page or user that started an Action hears its later result (two ways: a stream per request, or an address on the shared Push channel). Grilling turned it into a broader question:

- **Who should hear a later result** — **decided** (Q1): the **user**, on all tabs and devices; without a login, the session. Not only the tab: the user may have closed it or reloaded.
- **Levels instead of one perfect way** (the user, 2026-12-13): a perfect push costs complexity. Some projects (internal tools) can live with less and let the user reload. The developer should pick only the features the project needs.
- **Use cases first**: list them, then group them, so the developer can choose features from the groups.

A first ladder of levels (0 no push, 1 polling, 2 broadcast signals over SSE, 3 addressed signals, 4 progress streams) did not hold: the user's examples (a push to all users of a role; a push only to the component showing the data) are not steps on one scale but independent questions. The proposal is now **axes** (section 3).

## 2. Use cases

**Decided** (Q7′): this list, U1–U10, is complete.

| # | Use case | Example | Who receives | What reacts on the page | Must not be missed? | How fast |
|---|---|---|---|---|---|---|
| U1 | Shared data changed elsewhere | stock or a price changes; another clerk adds an order | everyone who may see it | the components showing it | yes (state) | seconds |
| U2 | Work for a role | a new order → all warehouse clerks; an approval waiting → all managers | a group (role) | a work queue, a badge or counter | yes | seconds |
| U3 | Own Action completed later | "your order was rejected", "your import is done" | the user, all tabs and devices | a notification area, and the components showing the record | yes | seconds |
| U4 | The record I look at changed | someone else edits order #42 while I view or edit it (conflict hint) | the viewers of one record (a group) | that record's components, an "edited by someone else" hint | yes | seconds |
| U5 | Progress of my long job | import 40 % … 80 % | the tab that started it | a progress bar | no (the result is U3) | live |
| U6 | Streamed output | token-by-token answer, log tail | the tab that asked | one area | no | live |
| U7 | System notices | a new version deployed (version skew), maintenance in 5 min, session expired, forced logout | everyone, or one user | the whole page (reload, banner, logout) | partly | seconds to minutes |
| U8 | Presence and collaboration | "Anna is viewing", typing, shared cursors | the viewers of one record | an indicator | no | live, both ways |
| U9 | Tenant-wide change | a setting changes for one customer of a multi-tenant system | a tenant | various | yes | seconds |
| U10 | Don't echo to the sender | the tab that ran the Action already fetched again after its own answer; the push about its own change makes it fetch twice | modifies any audience: *except the sender* | — | — | — |

Folded in, not separate: a nightly report that is ready (U3 or U2), a payment callback from an external system (U3), a message an admin sends to everyone (U7).

## 3. Axes

Each use case takes one value per axis; the developer picks the values the project needs, and pays only for those.

1. **Delivery**: none (the user reloads) · polling · SSE · WebSocket (only U8 needs it).
2. ***Audience*** (decided on the server): everyone · *group* (tenant, role: given by the identity, see QC1) · user · connection; modifier: except the sender.
3. **Payload**: signal, a UI event (U1–U4, U7, U9) · content stream (U5, U6) · two-way (U8).
4. **Durable or ephemeral**: a durable result is written into state that a Component route reads (proposed in Q2), so catch-up by `ChannelOpened` and a plain reload both find it; an ephemeral one (progress, presence) may be lost in a gap.

**What reacts on the page** is not an axis of the server (proposed in Q9): only components whose `hx-trigger` names the event fetch again, and a component not on the page does not listen. An id in the event narrows it, for example `hx-trigger="OrderChanged[detail.id=='42'] from:body"`; the Scaffolder's SSE sends only the event name today, no `detail` (*not confirmed* that hx-sse passes one through).

Where the cost lies:

- **Delivery** SSE brings the rules found so far on the map: heartbeat, `ChannelOpened` catch-up, `hx-sync="this:queue last"`, a Kafka group per replica.
- **Audience** other than everyone brings identity on the channel, a registry of open streams per audience, group membership and its authorisation, and an address that the fan-out across replicas carries.
- **Payload** content brings Valim's ordering problem and rendering per connection.

Why the old levels are not enough: a project that needs role pushes (U2) would also have to take everything below them on the ladder.

## 4. Prior art: how push frameworks name the audience

Read 2026-12-13. No source offers a formal taxonomy of use cases; the frameworks agree on a vocabulary for the audience.

| Framework | Everyone | A group (role, record, tenant …) | One user (all tabs and devices) | One connection | Everyone except the sender |
|---|---|---|---|---|---|
| ASP.NET Core SignalR | `Clients.All` | `Clients.Group(name)` | `Clients.User(id)`, the id from the `NameIdentifier` claim | `Clients.Caller`, `Clients.Client(id)` | `Clients.Others`, `Clients.OthersInGroup` |
| Spring STOMP | `/topic/…` | `/topic/<name>` | `convertAndSendToUser` → `/user/queue/…`, resolved to one destination per session of the user | `@SendToUser(broadcast=false)` | — |
| Socket.IO | `io.emit` | rooms, `io.to(room)` | a room per user (convention) | `socket.emit` | `socket.broadcast`, `socket.to(room)` |
| Laravel broadcasting | public channel | private channel (e.g. `orders.{id}`), authorised when joining in `routes/channels.php` | private user channel | — | `toOthers()`, by socket id (`X-Socket-ID`) |
| Phoenix PubSub | topic | topic; Presence tracks who is on it | topic per user, e.g. `"user:123"` | — | `broadcast_from` |
| Mercure (on SSE) | public topics | private updates, delivered only to subscribers whose JWT grants the topic | a topic per user | — | — |
| Rails Turbo 8 | — | `broadcasts_refreshes`: a record broadcasts a page refresh to its stream | a stream per user | — | — |

Lessons:

1. **A role is one kind of group.** Every framework has a named group (room, topic, channel); role, record viewers and tenant are all instances of it. Send to the group as one topic; looping over per-user channels turns one message into one per recipient (practitioner advice, not a primary source).
2. **Groups are authorised when a page joins**, not per message. SignalR's docs: groups are not a security feature. Laravel authorises a private channel when a client subscribes; Mercure delivers a private update only to a subscriber whose token covers the topic.
3. **Except the sender is common** (SignalR `Others`, Socket.IO `broadcast`, Laravel `toOthers`, Phoenix `broadcast_from`). Laravel sends the socket id as a header with the Action's request; with several servers, Reverb had to pass it through Redis and filter on the receiving side: the same fan-out problem as ours.
4. **One user means every connection of that user.** SignalR and Spring both resolve a user to all of the user's connections or sessions; a user on another server stays unresolved in Spring's multi-server setup unless the broker spans the servers.
5. **Turbo 8 went to signals.** 37signals moved from pushing rendered content (Turbo Streams) to `broadcasts_refreshes`: a record pushes "refresh" to its stream, the page fetches again and morphs. Several refreshes in a row collapse to the last one. This is TTA's UI event plus `hx-sync="this:queue last"`, with a stream per record as the audience (U4), and 37signals call it the simpler happy path.
6. **Keep the durable path apart from the live fan-out**: live pushes are best effort, durable results go elsewhere (practitioner advice). It supports Q2.

## 5. Design work still to do

- **Tenants contain groups** (the user, 2026-12-13). Decided on 2026-12-13:
  - **QA1** The tenant is a hard boundary: every audience lies inside one tenant; "everyone" means everyone in the tenant. Only a system notice (U7) from the operator crosses tenants.
  - **QA2** Audiences are named by a path that **always** starts with the tenant: `tenant/42`, `tenant/42/role/clerk`, `tenant/42/order/4711`, `tenant/42/user/sven`. A single-tenant system uses one fixed tenant too, so that a second tenant changes no path of the first (the user's correction: an optional tenant part would). A user is a group of one.
  - **QA3** Two kinds of membership: *given* by who you are (tenant, roles, user), read from the identity when the channel opens; *chosen* by what you look at (the viewers of a record), joined at the page's request and authorised like a fetch of that record. A page joins only what it could read.
  - **QA4** Only the push side of multi-tenancy is designed here; multi-tenancy in general (data separation, resolving the tenant) is out of scope for this map. The Scaffolder stays single-tenant.
  - **QB1** A tenant is named by a stable id, not by its name, for example `t20260131-1`, so that renaming a tenant changes no path. A single-tenant system has one such id, taken from configuration.
  - **QB3** Membership is checked when the channel opens; a change takes effect at the next opening. When the server learns of a change (logout, role revoked), it closes that user's open streams, so the page reopens and is checked again. Session expiry: ticket [#29](https://github.com/svene/2026-12-06_tta/issues/29).
  - **QB5** Fan-out: every pushed message carries its audience path; every replica receives every message (a Kafka group per replica) and delivers it to its own streams whose audiences match. No routing to the replica that holds a stream; the guide names the size where that stops paying.
  - **QB6** Except the sender (U10) stays out of the rules for now: the duplicate fetch is cheap with `hx-sync="this:queue last"`, and skipping it needs a tab id on every Action request and through the fan-out. The guide names it as an optimisation.
  - **QB1′** Every path segment is a stable id: the user is the identity provider's subject (`sub`), not a login name; a role is its key, not its label; a record is its id. Example: `tenant/t20260131-1/user/8f3a…`.
  - **QB2′** A fragment that shows one record (the user: not only a whole page, also a part that htmx swapped in) does not join a group of that record. It listens on a broader audience it already belongs to (a role, the tenant) and filters by the record id in the browser: `hx-trigger="OrderChanged[detail.id=='4711'] from:body"`. Accepted: the bare fact "order 4711 changed" reaches that wider audience (no data, inside the tenant). Rejected: (a) a join list collected from the page that reopens the channel when it changes (every reopen makes every listening component fetch again), (b) join and leave requests on a connection id (they may reach another replica than the stream, which brings back routing). Open: whether hx-sse passes an id with the event (`detail`), to check in a prototype.
  - **QB4′** Every connection has an identity with a subject, a tenant and roles, from one of three sources: **login** (OIDC; subject, roles and tenant from the token's claims), **anonymous** (public systems; the session is the subject, `…/session/<id>`, with the tenant and a role `anonymous`), **demo user** (dev and demo only; no login page, a fixed demo user and roles from configuration, a selector, by cookie or `?as=alice`, switches between a few demo users so that two windows show U2–U4 as different users; the build profile shuts it off elsewhere). Downstream code sees only the identity. In Quarkus the demo source is a custom `HttpAuthenticationMechanism` bean, which may authenticate a request on its own without an `IdentityProvider` (Quarkus guide "Security tips and tricks"); no built-in dev identity was found.
  - **QC1** No chosen groups: no page or fragment joins a group. All membership is given by the identity (tenant, roles, user or session) and read once, when the channel opens; the channel opens without parameters (`GET /ui-events`). This replaces the second kind of membership in QA3. A project where a record's id alone is sensitive narrows the audience on the server side, to the smallest given group allowed to see the record, never by joining.
  - **QC2** A UI event carries an optional id next to its name (for example `event: OrderChanged`, `data: {"id":"4711"}`, in the browser `detail.id`). The glossary's UI event changes to "a named signal, optionally with the id of the changed record", in the same commit as the guide, once a prototype confirms that hx-sse passes the id through.
- **Identity on the channel**: the Scaffolder's projects have no login and no session today; QB4′ gives the three sources.
- **Registry and fan-out**: which open streams belong to which audience, on each replica, and how the address crosses replicas (Kafka group per replica today carries no address).
- **Except the sender**: how the Action's request names its connection (a tab id, like Laravel's socket id), and whether this is worth it at all, given that `hx-sync="this:queue last"` already makes the duplicate fetch cheap.
- **How the axes are presented**: a guide section, a Technique with optional rules per value, and Scaffolder options.

## 6. The first grilling questions

Asked on 2026-12-13 and parked while the use cases and axes were worked out; all **decided** on 2026-12-13:

- **Q2** A result is state, not a message: a later result is always written into state that a Component route reads; the push carries only a signal (a name, optionally an id). This keeps the delivery values "none" and "polling" correct.
- **Q3** The Action rule stays: an Action answers nothing to render; its own stream is used only for progress (U5), never to deliver a later result.
- **Q4** The bare fact may reach a wider audience inside the tenant: settled by QB2′.
- **Q5 / Q8** Axes instead of one ladder: the developer picks one value per axis (section 3); some combinations make no sense and the guide lists them. Ticket [#31](https://github.com/svene/2026-12-06_tta/issues/31) becomes: which values the Technique specifies, and which are the Scaffolder's defaults.
- **Q6** #38 is answered by the audience axis: the page that asked hears its result because the UI event goes to its user (or session), the fragment filters by id, and the result is state. Neither of #38's two original ways (a stream per request, an address per connection) is used. #38 closes with this answer.
- **Q9** What reacts is decided in the browser, by event name and optional id: settled by QB2′ and QC2.
- **Q10** U6 (streamed output) and U8 (presence and collaboration) are named in the guide without a rule for now.

"Axis", as used here: one design question that can be answered independently of the others, with a small set of possible answers (its values); a project's push setup is one value per axis.

## Sources

Read 2026-12-13.

- Microsoft, [Use hubs in SignalR for ASP.NET Core](https://learn.microsoft.com/aspnet/core/signalr/hubs); [Manage users and groups in SignalR](https://learn.microsoft.com/aspnet/core/signalr/groups).
- Spring Framework reference, [User Destinations](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/user-destination.html).
- Socket.IO, [Rooms](https://socket.io/docs/v4/rooms/); [Emit cheatsheet](https://socket.io/docs/v4/emit-cheatsheet/).
- Laravel, [Broadcasting](https://laravel.com/docs/9.x/broadcasting) (older version; the current docs were not read); Pusher, [Excluding event recipients](https://pusher.com/docs/channels/server_api/excluding-event-recipients); Laravel Reverb [PR #275](https://github.com/laravel/reverb/pull/275) (`toOthers` with scaling).
- Phoenix, [Phoenix.PubSub](https://hexdocs.pm/phoenix_pubsub/Phoenix.PubSub.epub); [Presence](https://phoenix.hexdocs.pm/presence.html).
- Mercure, [Authorization](https://mercure.rocks/docs/1.0/concepts/authorization); [draft-dunglas-mercure-08](https://www.ietf.org/ietf-ftp/internet-drafts/draft-dunglas-mercure-08.txt).
- Hotwire, [Turbo handbook: page refreshes](https://turbo.hotwired.dev/handbook/page_refreshes); 37signals, [A happier happy path in Turbo with morphing](https://dev.37signals.com/a-happier-happy-path-in-turbo-with-morphing/); [turbo-rails `Turbo::Broadcastable`](https://rubydoc.info/github/hotwired/turbo-rails/Turbo/Broadcastable).
- Quarkus, [Security tips and tricks](https://quarkus.io/version/3.40/guides/security-customization/) (a custom `HttpAuthenticationMechanism`).
- Practitioner blog, not a primary source: [Design Slack — fixing WebSocket fan-out amplification](https://thecodeforge.io/system-design/design-slack/).
- The Scaffolder's `OrderEventReceiver` on main at 5b1f506: broadcasts `OrderReceived` to every open page; no login or session in generated projects.
