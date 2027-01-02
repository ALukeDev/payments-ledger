# Payments Ledger: Design Specification

| | |
|---|---|
| **Author** | Andrew Luke |
| **Status** | Draft |
| **Last updated** | 2026-12-17 |

## 1. Summary

The payments ledger lets users hold accounts and send money to each other. It records every movement of money as balanced, append-only entries in Postgres, and publishes events to Kafka so that other services can react without being part of the payment.

The system has two services:

- **Ledger** owns users, login, accounts, transfers and entries.
- **Notifications** consumes transfer events and tells recipients about them.

The design puts correctness ahead of throughput. A transfer must happen exactly once or not at all, even when clients retry, requests race or components fail.

## 2. Scope

### In scope

- Register, log in and log out
- Open an account and add test money
- Transfer money between users
- View balance and transaction history
- Notify the recipient of a transfer
- Audit view for administrators

### Designed for, built later

- Transfers to other banks, using a simulated bank
- Two-factor login with an authenticator app
- OAuth 2.0 access for third-party apps, with limited scopes
- Read-only balances from other banks through Open Banking, using a provider's test environment

### Out of scope

- Real bank connections and card payments
- Multiple currencies (amounts carry a currency, but only GBP is accepted)
- Interest, fees and overdrafts

## 3. Requirements

### Correctness rules

These must hold at all times:

1. The entries for every transfer sum to zero.
2. Entries are never updated or deleted. Mistakes are corrected with a reversing transfer.
3. A customer account never goes below zero.
4. Repeating a request with the same idempotency key moves money at most once.
5. A user can only send money from, and view, accounts they own.
6. Every committed transfer event is eventually published.

### Scale

| Measure | Estimate | Basis |
|---|---|---|
| Users | 1 million | Assumption |
| Transfers per day | 2 million | 2 per user |
| Average rate | 23 per second | 2,000,000 / 86,400 |
| Peak rate | 230 per second | 10x average, for paydays and busy hours |
| Entries per day | 4 million | 2 per transfer |
| Entries per year | About 1.5 billion | 4 million x 365 |

One Postgres primary is expected to handle this. [Load tests](#load-test-results) reached the peak rate on a laptop-sized machine. The first limit is contention on a single busy account.

### Service targets (proposed)

| Target | Objective |
|---|---|
| Transfer API availability | 99.9% over 30 days |
| Internal transfer latency | 99% under 500 ms |
| Notification delay | 99% sent within 60 seconds of the transfer |

## 4. Architecture

```mermaid
flowchart LR
    Client[Client app] -->|HTTPS| LB[Load balancer]
    LB --> Ledger[Ledger service]
    Ledger --> LedgerDB[(Ledger Postgres)]
    LedgerDB -->|unpublished events| Relay[Outbox relay]
    Relay --> Kafka[[Kafka]]
    Kafka --> Notifications[Notifications service]
    Notifications --> NotificationsDB[(Notifications Postgres)]
```

**Ledger service.** Accounts and transfers stay in one service because moving money depends on a single database transaction. Login is a separate module inside this service.

**Outbox relay.** Reads unpublished rows from the outbox and publishes them to Kafka. It runs inside the ledger service, with one instance publishing at a time.

**Notifications service.** Has its own database and no direct access to the ledger's. It can be slow or unavailable without affecting payments.

The two services share no code. The notifications service has its own copy of the event's shape, with only the fields it uses, so either service can be changed and released without the other.

### Modules in the ledger service

Each package owns its tables and keeps its classes package-private. Another package gets only the few public methods it needs.

| Package | Owns |
|---|---|
| `account` | Accounts, balances, the `Ledger` component and reconciliation |
| `transfer` | Payment requests and idempotency keys |
| `user` | Users and stored passwords |
| `registration` | Sign-up links and creating users |
| `login` | Sessions, trusted devices, login limits and `SignOut` |
| `passwordreset` | Reset links and changing a forgotten password |
| `email` | The emails the service sends, and sending them |
| `security` | Shared pieces: secret tokens, link storage, rate limits, the security event log and access for other services |
| `outbox` | Events waiting to be published, and the relay that sends them to Kafka |
| `password` | Password rules, hashing and the breach check |
| `database` | Helpers shared by repositories, such as storing times in UTC |
| `web` | Request filters, such as the reply when the database is down |
| `observability` | Log export |

Trusted devices stay in `login`: only login reads them, and only `SignOut` deletes them. A package of their own would make their repository public for no gain.

`SignOut.everywhere` is the only way to end all of a user's sessions and remove their trusted devices. Log out everywhere and password reset both call it, so a future flow such as resetting two-factor login cannot forget the devices.

Every email the service sends is one case of a sealed `Email` type. Each case writes its own subject and body, and one `Mailer` sends them all and counts each by type. Adding a case without a metric name fails to compile.

## 5. Data model

Amounts are whole numbers of minor units (pence). Identifiers are UUIDs. Each table or column is added with the first feature that uses it.

| Table | Key columns | Notes |
|---|---|---|
| `registration_links` | email, token_hash, created_at, expires_at | One current link per email address. Only a hash of the token is stored |
| `users` | id, email, name, password_hash, demo, created_at | Email is unique. A demo user has no password, and nobody else can be without one. Phone and home address are not collected |
| `accounts` | id, user_id, type, name, sort_code, account_number, currency, balance, created_at | A user can have several accounts, told apart by name. Unique on sort_code and account_number. Only `id`, `type`, `currency` and `created_at` are set for system accounts |
| `transfers` | id, type, from_account_id, to_account_id, amount, currency, payee_name, created_at | Amount must be positive. `payee_name` is what the sender typed, for payments only. `status` and `reverses_transfer_id` are added with external transfers |
| `entries` | id, transfer_id, account_id, amount, created_at | Signed amount. Rows cannot be changed or deleted |
| `reconciliation_checkpoints` | account_id, balance | Total of the account's older entries |
| `reconciliation_boundary` | entry_id | One row. The last entry the checkpoints cover |
| `idempotency_keys` | user_id, key, request_hash, response_status, response_body, created_at | Unique on user_id and key. Kept for 24 hours |
| `outbox` | id, event_type, message_key, payload, trace_parent, created_at, published_at | `id` is also the event ID. `message_key` is the Kafka key. `published_at` is empty until the event is published |
| `sessions` | token_hash, user_id, created_at, last_active_at, authenticated_at, expires_at | One row per signed-in device. `authenticated_at` is when the password was last entered. Deleted on logout |
| `security_events` | id, user_id, type, ip_address, device, created_at | Sign-in history, append-only. Attempts on unknown emails have no user, and the email is not stored |
| `login_attempts` | subject_hash, attempts, window_ends | Counts login attempts per account, IP address and trusted device, and email requests per IP address. All are stored as hashes |
| `trusted_devices` | token_hash, user_id, created_at, last_used_at, expires_at | One row per browser that has logged in. Only a hash of the token is stored |
| `password_reset_links` | email, token_hash, created_at, expires_at | One current link per email address. Only a hash of the token is stored |
| `external_payments` | transfer_id, sort_code, account_number, payee_name, bank_reference | Added with external transfers |

The notifications service has its own database with one table:

| Table | Key columns | Notes |
|---|---|---|
| `notifications` | id, event_id, account_id, transfer_id, amount, currency, completed_at, created_at, sent_at, next_attempt_at, attempts, trace_parent | One per payment, for the receiving account. Unique on event_id. `next_attempt_at` is empty once the email is sent or given up on, or the owner has no address |

### Balances

Entries are the source of truth. `accounts.balance` is a cached copy for customer accounts, updated in the same transaction as the entries. A database constraint stops it going below zero.

### Enforcement in Postgres

The database enforces the correctness rules, so they hold even if application code is wrong or bypassed:

- **Balanced transfers.** A trigger checks each transfer when the transaction commits. It must have exactly two entries: the transfer amount taken from the sending account and added to the receiving one. The check waits until commit because the first entry on its own never balances.
- **Append-only history.** Triggers reject any update, delete or truncate on `transfers` and `entries`.
- **No overdrafts.** A check constraint stops a customer balance going below zero. The API already returns `availableBalance` and `overdraftLimit`, so clients never assume that the balance is what can be spent. The limit is always zero and is not stored until overdrafts are built.

### Reconciliation

Every 10 minutes, a job checks that all entries sum to zero and that every cached balance matches its entries. It publishes both results as metrics and logs each mismatched account. Any value above zero is an incident.

**Checkpoints.** Adding up every entry on every run gets slower for ever. Instead, `reconciliation_checkpoints` holds the total of each account's older entries, and `reconciliation_boundary` holds the ID of the last entry they cover. A run:

1. Moves the boundary up to entries one hour old, and adds the ones it passes to the checkpoints.
2. Compares each balance with its checkpoint plus the entries after the boundary.

With 6 million entries, a run took 66 ms, against 1.8 seconds when it read them all. The cost now depends on the number of accounts and the last hour of entries, not on history.

**Why the boundary stays an hour behind.** Entry IDs are assigned on insert, but entries become visible on commit. If the boundary moved past an entry that had not committed yet, no later run would count it. Transfers take milliseconds, so an hour is far more than enough. If one ever did take longer, its accounts would be reported as mismatched. The mistake is a false alarm, not a missed problem.

**One snapshot.** The boundary, checkpoints, entries and balances are read in one repeatable-read transaction. Otherwise another instance could move the boundary between two reads, and some entries would be counted twice.

**No foreign key to accounts.** Inserting a row with one would lock the account, and payments lock the same accounts. The first checkpoint would then hold up payments while it added up every entry. Accounts are never deleted, so the key would protect nothing.

**Daily check of history.** Every night at 03:00 UTC, a second job adds up the old entries again and compares them with the checkpoints. Without it, a change to an old entry would never be noticed, because the regular check no longer reads old entries. Triggers already block such changes, so this catches a trigger that was bypassed.

**If a checkpoint is wrong**, find out why before anything else. Then empty `reconciliation_checkpoints`, set the boundary back to the zero UUID, and the next run rebuilds both from the entries.

### System accounts

Every movement needs two sides, including money entering or leaving the system:

- **Test funding** is the other side of test deposits.
- **Settlement** represents money owed to or from other banks.

System accounts have no cached balance. Their balance is calculated from entries, so transfers do not queue for a lock on one shared row. They are read without a lock, and a test confirms that a deposit completes while another transaction holds the funding account's row.

### Posting to the ledger

Every kind of transfer goes through one component, `Ledger`, in the `account` package. Nothing else can write transfers, entries or balances.

1. `lock(from, to)` locks the customer accounts with one `SELECT ... ORDER BY id FOR UPDATE`, so always lowest account ID first, and reads system accounts without a lock.
2. The caller makes its own checks on the locked accounts, such as ownership and balance.
3. `post(type, accounts, amount, currency, payeeName)` inserts the transfer and its two entries and updates the cached balance of each customer account, all in one statement.

Both methods require an existing transaction and fail without one, because a lock taken outside a transaction is released straight away. `post` only accepts accounts returned by `lock`, so a caller cannot post without locking first. `post` also writes the outbox row, so every transfer type publishes its event.

## 6. Transfers

### API

```http
POST /transfers
Cookie: __Host-session=<session token>; XSRF-TOKEN=<csrf token>
X-XSRF-TOKEN: <csrf token>
Idempotency-Key: 5f0c7a52-0c0e-4b7e-9d39-3f4f7c1f6a10
Content-Type: application/json

{
  "fromAccountId": "0b0f0c1e-6a57-4c0b-8a43-0d5a3f1c2b11",
  "toAccountId": "c2a4e9d0-1f5b-4e6f-9b1a-7e8d9c0a1b22",
  "amount": 5000,
  "currency": "GBP",
  "payeeName": "Grace Hopper"
}
```

| Status | Meaning |
|---|---|
| `201 Created` | Internal transfer completed |
| `202 Accepted` | External transfer pending |
| `400 Bad Request` | Invalid request or missing idempotency key |
| `401 Unauthorized` | Missing, expired or cancelled session |
| `403 Forbidden` | The password must be entered again to pay someone new, or the CSRF token is missing or wrong |
| `404 Not Found` | Account does not exist, or the sending account is not the caller's |
| `422 Unprocessable Content` | Insufficient funds, or the key was reused with different details |
| `503 Service Unavailable` | Too many payments are using one of the accounts, or the database is down. Send the same key again |

Errors use the standard problem-detail format (RFC 9457).

### Internal transfer

All of these steps run in one database transaction:

1. Insert the idempotency key. If it already exists, compare the request hash, then return the saved response or reject the mismatch.
2. Read whether the user has paid this account before.
3. Lock both account rows with one `SELECT ... FOR UPDATE`, lowest account ID first.
4. Check that the caller owns the sending account.
5. Check the balance. Then, for an account the user has never paid, check that the password was entered recently.
6. Insert the transfer and its two entries, and update both cached balances.
7. Insert the event into the outbox.
8. Save the response against the idempotency key, then commit.

**Holding the locks for less time.** Payments that share an account happen one at a time, so the time its lock is held sets how many it can take. Each statement sent while holding it adds a round trip to the database. Steps 3 and 6 are single statements for that reason, and step 2 comes before the lock.

Reading step 2 early is safe because the answer can only change from no to yes: payments are never deleted. At worst, someone making two first payments at once is asked for their password when they did not need to be. The balance has no such guarantee, so it is only read under the lock.

An insufficient-funds response is also saved, so a retry with the same key gets the same answer. Validation and authorisation failures roll back and are not saved.

**Simultaneous retries.** The unique constraint makes the second request wait for the first to finish. It then returns the first request's result.

**Simultaneous payments.** The balance is read only after the lock is held, so the second payment sees the result of the first.

**Busy accounts.** Payments that share an account wait for its lock, and each one holds a database connection while it waits. Without a limit, one busy account could take every connection and stop everyone else's payments.

So before a payment opens a transaction, it needs a place on both of its accounts. Each account has 4 places, out of 10 connections. A payment waits up to 250 ms for its places, without holding a connection, and is then refused with `503` and `account_busy`. Nothing has been written at that point, so the same key can be sent again. The front end already does this for any `503`.

- **The limit is kept in memory**, separately in each instance. It protects that instance's connections, which are not shared either, so the instances have nothing to agree on.
- **It does not replace the database lock.** The lock is still what keeps balances correct. If the limit failed, payments would be slower, not wrong.
- **It protects against one or two busy accounts, not many.** Three at once could still take every connection.

**Deadlocks.** Locking in a fixed order prevents two opposing transfers from blocking each other. A test confirms that locking the sender first instead does deadlock. Deadlocks are not retried, because one would mean a bug in the locking order.

### External transfer

| Status | Meaning |
|---|---|
| `PENDING` | Money reserved, outcome not yet known |
| `COMPLETED` | The other bank confirmed the payment |
| `FAILED` | The other bank confirmed it did not pay |

1. Move the money from the sender to the settlement account and return `202 Accepted`.
2. Send the payment to the other bank outside the database transaction, using our own unique reference.
3. On confirmation, mark it `COMPLETED`. On a confirmed failure, mark it `FAILED` and create a reversing transfer.
4. On a timeout, leave it `PENDING`. Check the outcome, or resend with the same reference.
5. Alert a person if it stays pending beyond an agreed limit.

A timeout is never treated as a failure, because the other bank may have paid.

### Other endpoints

| Endpoint | Purpose |
|---|---|
| `POST /registrations` | Request a sign-up link, always `202` for a valid email address |
| `POST /registrations/complete` | Use the link to choose a name and password and create the user |
| `POST /demo-users` | Create a demo user and log them in. The endpoint only exists on the demo site |
| `GET /site` | Say whether this is the demo site |
| `POST /sessions` | Log in |
| `DELETE /sessions/current` | Log out |
| `POST /sessions/current/reauthentication` | Enter the password again before a risky action |
| `DELETE /sessions` | Log out everywhere |
| `POST /password-resets` | Request a reset link, always `202` for a valid email address |
| `POST /password-resets/complete` | Use the link to choose a new password |
| `GET /users/me` | View the signed-in user |
| `POST /accounts` | Open an account, with an optional name |
| `POST /accounts/{id}/test-deposits` | Add up to £10,000 of test money. The endpoint only exists when enabled, which is in local development and tests |
| `GET /accounts` | List the user's accounts |
| `GET /accounts/{id}` | View balance |
| `GET /accounts/{id}/entries` | View history, with cursor pagination |
| `POST /payees/check` | Find an account by its numbers and check the name |
| `GET /transfers/{id}` | View transfer status |
| `GET /internal/accounts/{id}/contact` | Email address of an account's owner, for other services only |
| `GET /admin/audit/transfers` | Audit view, administrators only |

### Finding someone to pay

A user pays someone by sort code and account number, as at any UK bank. Searching by email or name would show who has an account here.

1. The user enters the numbers and the name of the person they mean to pay.
2. `POST /payees/check` finds the account and says whether the name matches its owner. It never returns the real name.
3. The payment is then sent to the account ID from the reply.

- **Account numbers are random,** not counted upwards. Neighbouring numbers therefore say nothing, and a number does not show how many accounts exist. A number that is already taken is replaced by another before the account is opened.
- **Every account has the same made-up sort code,** `999999`. It is stored with each account because external payments will need both numbers.
- **The name check** ignores capitals, accents, apostrophes and other punctuation. Everything else must match, so a missing surname or a misspelling does not. A near match is not reported separately, because that would help someone guess.
- **A name that does not match is a warning, not a refusal.** People use short and former names, so the user decides.
- **Each user can make 20 checks an hour.** Without a limit, one user could test every number to find real accounts, or try names against one.
- **The details are in the request body,** not the URL, so they do not appear in access logs.

### Who was paid

A payment can carry `payeeName`, the name the sender typed. The sender's history shows it.

- **It is the typed name, not the owner's.** Showing the real one would undo the privacy of the name check.
- **Only the sender's history returns it.** People type nicknames, which the person paid should not see.
- **It is optional.** Payments between the user's own accounts have none, and neither do payments made before it was added.
- **It is part of the request hash,** so a key cannot be reused with another name. A request without a name has the same hash as before, so a payment that is retried across the release is still recognised.
- **It is not in the event or the logs,** because it is personal data.
- **It cannot be corrected or deleted,** because transfers are append-only. It is part of the record of what the user asked for.

## 7. Events

The ledger writes each event to the outbox in the same transaction as the transfer. This avoids a transfer being saved without its event, or an event being sent for a transfer that rolled back.

The cost is that a failed outbox insert also fails the payment. That is the better failure: the client sees it and can retry with the same key, whereas a transfer without its event would go unnoticed. Kafka and the notifications service are not part of the transaction, so neither can fail a payment.

`Outbox.add` requires an existing transaction and fails without one.

### Event contents

`transfer.completed` is written for every transfer, including test deposits:

```json
{
  "transferId": "0198c5a0-7c1e-7b52-9f0a-3f1f0f6f2b11",
  "transferType": "payment",
  "fromAccountId": "0198c59f-11aa-7d0e-8a44-5b0a1c2d3e4f",
  "toAccountId": "0198c59f-2b3c-7e1f-9b55-6c1b2d3e4f50",
  "amount": 5000,
  "currency": "GBP",
  "completedAt": "2026-12-31T12:00:00Z"
}
```

Events carry the details of the transfer, not just its ID. With only an ID, every consumer would have to call the ledger for each event, so it would stop working when the ledger did, and replaying old events would send the ledger a burst of requests. Transfers never change once written, so the copy cannot go stale.

Consumers ignore fields they do not know. New fields are therefore safe to add. Removing a field or changing its meaning needs a new event type.

### Publishing

Every second, each instance of the ledger service runs the relay:

1. Try to take a Postgres advisory lock. If another instance holds it, stop.
2. Read up to 500 unpublished events, oldest first.
3. Send them to the `ledger.transfers` topic and wait for Kafka to confirm each one.
4. Set `published_at` on the confirmed events and commit, which releases the lock.
5. If the batch was full, start again straight away.


- **Delivery** is at least once. The relay may publish an event twice if it stops before recording success.
- **Duplicates** are handled by consumers, which store the event ID with their result and skip repeats.
- **Finding unpublished events** relies on `published_at` being empty, not on remembering the last event ID. IDs are assigned on insert, but a row only becomes visible on commit. A transfer that commits late would have a lower ID than one already published, and a relay that only looked past the last ID would never send it.
- **Ordering** uses the transfer ID as the Kafka message key, so events for one transfer stay in order. An account ID would not work as well: a transfer has two accounts and a message has one key, and a busy account would overload one partition.
- **One event per key at a time.** If a batch holds two events for the same transfer, only the first is sent. The second waits until the first is recorded as published, so a failed send cannot put them out of order.
- **One bad event** that Kafka refuses, for example because it is too large, holds back only its own transfer. Others in the batch are still published.
- **Kafka outages** end the run after 5 to 15 seconds. The next run tries again, and nothing is lost.
- **Consumer failures** depend on the cause. See "The notifications consumer" below.
- **Personal data** is left out of events, which carry IDs, amounts and statuses only. Event contents are not logged when a send fails.
- **Published events** are deleted after 7 days.

The `event_id` and `event_type` headers identify each message, so a consumer can skip a duplicate without reading the body. A `traceparent` header links it to the request that caused it.

**Why an advisory lock.** Locking rows with `SKIP LOCKED` would let instances publish in parallel, but two of them could then send events for one transfer out of order. The lock belongs to the transaction, so Postgres releases it if the instance dies. The cost is one database connection held while waiting for Kafka, for up to 15 seconds in an outage.

**Why a fixed rate.** All jobs with a fixed delay share one thread, so a slow reconciliation would stop events being published, and a Kafka outage would hold up every other job. Fixed-rate runs each get their own thread. They can overlap, and the lock makes the extra run stop.

**Topic.** Locally, Kafka creates the topic on first use with 6 partitions. In production it would be created in advance, with 3 replicas. Changing the number of partitions later moves keys between partitions, so order is not guaranteed across the change.

### The notifications consumer

The notifications service turns each payment event into a notification for the receiving account. Test deposits and event types it does not know are ignored, so the ledger can add events without breaking it.

**Duplicates.** The event ID is stored on the notification itself, so there is no moment when one is saved without the other. The service checks for the ID first, and a unique constraint catches two instances handling the same event at once. The one that loses fails, tries again and finds the event already handled.

**Failures.** What happens depends on whether trying again could help:

| Cause | Response |
|---|---|
| The event cannot be read | Move it to `ledger.transfers-dlt` straight away |
| The notifications database is down | Keep trying, up to 30 seconds apart, until it returns |
| Anything else | Try 4 more times over 15 seconds, then move it to `ledger.transfers-dlt` |

A failing event blocks later ones on its partition, which is why unreadable events are not retried. A database outage is different: every event would fail, so giving up would move them all to the dead-letter topic and someone would have to replay them. Waiting costs nothing, because Kafka keeps the events.

**Email addresses** come from the ledger when an email is about to be sent. They are not in events or in the notifications database, so there is one copy to correct or delete. Copying them from user events was rejected: the services would be fully independent, but personal data would stay in Kafka and in a second database. The cost is that emails wait while the ledger is down.

### Sending notification emails

Every second, each instance of the notifications service:

1. **Claims** up to 50 notifications that are due, in one short transaction. Claiming sets `next_attempt_at` to a minute ahead, so no other instance picks them up.
2. **Sends** them at the same time, each on its own thread: ask the ledger for the address, then send the email. No database transaction is open while waiting for either.
3. **Records** `sent_at` and clears `next_attempt_at`.

**Failures.** If anything goes wrong, or the service stops halfway, nothing is recorded and the notification is due again when its time comes. The gap starts at a minute and doubles, up to an hour. After 24 hours the service gives up, because news of an old payment is no longer useful. It also gives up if the account has no owner.

**An email can be sent twice**, if the service stops after sending and before recording it. A mail server and a database cannot share a transaction, so the choice is between sometimes twice and sometimes never. A repeated "you received a payment" email is harmless, and a missing one is not.

**Why `SKIP LOCKED` here and an advisory lock in the relay.** Emails do not depend on each other, so instances can share the work. The relay has to keep each transfer's events in order.

**Clean-up.** Notifications are deleted 30 days after the payment, once the email is sent or given up on. This has to be longer than Kafka keeps events, which is 7 days by default. If a notification went first and its event were read again, the person would be emailed again.

**Contents.** The email gives the amount and time only. It does not name the sender, and it has no link, so users do not learn to trust links in payment emails.

## 8. Security

### Registration

1. The user enters an email address and is always told to check their inbox.
2. A new address is sent a sign-up link. A registered address is told that it already has an account.
3. The link lets the user choose a name and password. Only then is the `users` row created.

- **The response is the same** for new and registered addresses, and the email is sent in the background, so neither the reply nor its timing reveals who has an account.
- **The password is set last**, so nobody can set a password on an account for an address they do not control.
- **Links** expire after an hour and work once. Using the link and creating the user happen in one transaction, so a repeated request cannot create a second user. The token is in the URL fragment, which browsers do not send to servers.
- **Repeat requests** within a minute send nothing. After that, a new link replaces the old one.
- **Each IP address** can make 10 requests an hour. Further requests get `429` with `Retry-After`, so a script cannot make us email thousands of addresses. The check comes before any other work and counts new and registered addresses alike, so it reveals nothing about who has an account.
- **Lost emails** are not recovered. The user can request another link, so an outbox is not needed here.

### Login

Login flows are written in this project. Password hashing uses Spring Security and established libraries, not custom cryptography.

- **Passwords** are 15 to 128 characters, with no rules about symbols or numbers.
- **Breached passwords** are rejected using Have I Been Pwned, which receives only the first five characters of the password's SHA-1 hash. If it is unavailable, registration continues without the check and the failure is logged.
- **Password storage** uses Argon2id with a random salt for each user.
- **Sessions** are stored in Postgres and checked on every request, so logging out takes effect on the next request. Only a hash of the random session token is stored.
- **Log out everywhere** deletes all of the user's sessions and trusted devices.
- **Expiry** is 15 minutes without activity, or 12 hours in total. Activity is recorded at most once a minute.
- **The session cookie** is `HttpOnly`, `Secure` and `SameSite`. Requests that change data are also protected against cross-site request forgery.
- **The CSRF token** is replaced at login and then stays the same until the next login. Replacing it at login means a token planted in the browser beforehand is no use. It is not replaced on other requests, because a page that reads and changes data at the same time could then send a token that had just been replaced, and be refused.
- **Entering the password again.** Paying another user's account for the first time needs a password entered in the last five minutes, at login or through `POST /sessions/current/reauthentication`. Without one the service answers `403` with `reauthentication_required`. This limits what someone with a stolen session or an unlocked computer can do.
  - **The session token is replaced** when the password is accepted, and the old one stops working at once. Otherwise a stolen copy of the token would gain the same five minutes. The session's 12-hour limit does not move.
  - **A wrong password** is `422`, not `401`, because `401` always means there is no session. It counts towards the login limits below.
  - **The refusal is not stored** against the idempotency key, so the same payment can continue afterwards. A repeat of a payment that already completed gets its stored reply without the check.
  - **An account counts as paid before** once any of the user's accounts has sent it a payment. Being paid by it does not count.
- **Login attempts** are limited to 10 per account and 100 per IP address every 15 minutes. A successful login resets the account's count. The same limits apply to unknown emails.
- **Trusted devices** skip the account limit, so someone using up the attempts on purpose cannot keep the owner out. See below.
- **Sign-in history** is kept separately from sessions, so it survives logout.
- **Failed logins** give the same error and do the same work whether or not the email address is registered. The real reason is only recorded internally.

### Trusted devices

A successful login sets a second cookie, `__Host-device`, holding a random token. Only its hash is stored.

- **On a later login** from that browser to the same account, the account limit is replaced by a limit of 10 attempts for that device. The IP address limit still applies. A stolen laptop therefore cannot guess without limit.
- **Trust comes from the password alone for now.** It only lifts the account limit, which is no help to someone who already has the password. Once two-factor login exists, a device will be trusted only after both factors, because "remember this device" will then also skip the second step.
- **Expiry** is 30 days without a login from that device, or 90 days in total. The idle limit covers a sold or forgotten computer. Neither limit stops a thief who keeps using the device, so revoking is the real control.
- **Revoking.** Log out everywhere and password reset both remove every trusted device. Logging out of one session leaves the device trusted.

### Password reset

1. The user enters an email address and is always told to check their inbox.
2. A registered address is sent a reset link. An unknown address is sent nothing.
3. The link lets the user choose a new password, which goes through the same length and breach checks as registration.
4. The user then logs in with the new password.

- **Links** expire after 15 minutes and work once. A reset link is as good as the password, so it lives much shorter than a sign-up link. Requesting a new link cancels the old one, with the same one-minute cooldown as registration.
- **The response and the work are the same** for registered and unknown addresses. A link row is stored for every request, and the email is sent in the background.
- **Each IP address** can make 10 reset requests an hour, counted separately from sign-up requests and in the same way for registered and unknown addresses.
- **A successful reset** ends every session, revokes every trusted device, clears the account's login attempts, records a `PASSWORD_RESET` security event and emails a notice that the password was changed. All of this except the email happens in one transaction.
- **No automatic login.** Signing in straight from the link would let anyone who can read the user's email skip two-factor login once it exists. Sending the user through the login page also keeps every sign-in on one path.
- **The token is in the request body**, not the URL path, so it does not appear in access logs.

### Public demo

On the demo site, `POST /demo-users` creates a user with two accounts and some history, and logs them in. It is off unless `ledger.demo.enabled` is set. The demo has its own deployment and database.

- **Registration is absent** while the demo is on, so the site cannot be used to send email. `GET /site` tells the login page which of the two to offer, and gives the made-up person's account details.
- **A demo user has no password.** The `demo` column marks them, and a database constraint allows a missing password only there. Their email address ends in `.invalid`, which can never receive email. Logging in, password reset and payment emails all skip them.
- **Paying someone new** does not ask a demo user for a password, because there is none to enter. Everyone else is still asked. The column is read from the database when the check would otherwise refuse, so nothing in a request can claim to be a demo user.
- **Limits.** Each IP address can start 10 demos an hour, and there can be 5,000 demo users in total. Starts take turns on a lock while counting, so simultaneous ones cannot pass the total. Taking turns is acceptable because a start is a few short statements.
- **Everything is created in one transaction,** through the same posting code as real payments. A failure leaves no half-made user, and the sample history reconciles like any other.
- **One made-up person is shared** by every visitor. Visitors cannot see that person's account, so they cannot see each other's payments to it.
- **Only JSON is accepted.** Another site can make a browser send a plain form without asking, but not JSON. Otherwise it could swap a visitor's session for a new one.
- **Clean-up** is a scheduled wipe of the whole database, set up with the hosting. Entries cannot be deleted one at a time, and the demo must not weaken that rule.

Creating real users with a shared, published password was rejected. Visitors would see and spend each other's money, and anyone could lock the others out.

### Access control

- The caller's identity comes from the session, never from the request body.
- The service checks account ownership on every read and transfer.
- Another user's account returns `404`, so callers cannot discover which accounts exist.
- The audit view requires the administrator role, and each use is logged.

### Calls from other services

`GET /internal/accounts/{id}/contact` gives the notifications service the email address of an account's owner. It is the only endpoint for other services. It answers `204` for a demo user, who has no address, so the email is skipped without raising an alert.

- **A shared token.** The caller sends a random secret as a bearer token. The ledger's settings hold only its SHA-256 hash, so reading them does not reveal it. With no hash configured, every request is refused.
- **Rotation.** Settings can list several hashes, so a new token can be added before the old one is removed.
- **Kept apart from user sessions.** `/internal` has its own security rules. A session cookie does not work there, and the service token does not work anywhere else. No cookie is read, so there is no CSRF risk to guard against.
- **Not public.** The load balancer must not forward `/api/internal`. The token still protects it if that is misconfigured.

A shared token cannot say which service is calling. That is enough for one caller. With several, short-lived tokens from an identity provider or mutual TLS would be the next step.

### Behind a load balancer

The site and the API share one origin, so the service serves everything under `/api`. It is set once as the context path, and controllers do not repeat it. The CSRF cookie is set for `/`, not `/api`, because the pages that read it are outside `/api`.

The service runs behind a load balancer that ends TLS. Without care, every request would appear to come from the load balancer, so all users would share one IP address limit and every security event would record the same address.

- **Client addresses** come from the `X-Forwarded-For` header, but only when the request arrives from a trusted proxy. Clients can write anything in that header, so it is ignored from any other source.
- **The address used** is the right-most one in the header that is not a trusted proxy. Entries further left were written by the client and may be forged.
- **Trusted proxies** are listed per environment in `server.tomcat.remoteip.internal-proxies`. The default trusts none, so a missing setting fails safe: limits apply to the load balancer's address instead of to forged ones.
- **The service is reachable only through the load balancer**, so a client cannot connect directly from inside the trusted range.

Rate limits sit in two layers:

- **At the edge**, coarse per-IP address limits turn away floods before they cost any database work.
- **In the service**, limits that need knowledge only the service has: the normalised email address, trusted devices, and clearing the count after a successful login. A botnet guessing one password from thousands of addresses passes every per-IP address limit, so only the account limit stops it.
- The service's own per-IP address limits stay as a safety net if the edge is misconfigured or bypassed, set looser than the edge's.

### Containers

`docker compose --profile app up -d --build --wait` builds and starts everything, and needs only Docker. Without the profile, Compose starts just the databases, Kafka, Mailpit and Grafana, for running the services from source.

- **One address.** A Caddy container serves the site and forwards `/api` to the ledger. It is the only part of the app with a published port, so it is the load balancer described above. The services and their health and metrics ports can be reached only from the other containers.
- **`/api/internal` is refused** by Caddy with an empty `404`. Other spellings, such as an encoded letter, a doubled slash or `..`, are refused too, either by Caddy or by Spring's own checks. The notifications service calls the ledger directly.
- **Client addresses.** Caddy replaces any `X-Forwarded-For` sent by the client, and the ledger trusts that header only from Docker's private address ranges. On one computer every visitor still appears as Docker's own gateway, so they share the IP address limits.
- **The images** hold the packaged service and a Java runtime, without the build tools. Nothing runs as root. Libraries are a separate layer from the service, so a code change replaces a small layer.
- **Settings** come from environment variables, so the same image runs anywhere. The Compose file uses the `local` profile's throwaway passwords. Hosting must supply its own.
- **Health checks** use the readiness endpoint. Caddy starts once the ledger is ready.
- **Tested in CI.** Two people sign up through real emails and one pays the other, in a browser, against the images.

Serving the site from the ledger itself was rejected. It would save a container, but every change to a page would mean releasing the ledger, and the ledger would need to handle certificates once hosted.

### Main threats

| Threat | Control |
|---|---|
| Sending from someone else's account | Ownership check in the service |
| Double spending through simultaneous requests | Row locks and balance constraint |
| Replayed payment request | Idempotency key |
| Password guessing | Rate limits and slow password hashing |
| Stolen session | Short inactivity limit and log out everywhere |
| Stolen device | Per-device attempt limit, and log out everywhere or password reset revokes trust |
| Stolen reset link | 15-minute lifetime, single use, and an email when the password changes |
| Flooding inboxes with sign-up or reset emails | One-minute cooldown per address and 10 requests per IP address an hour on each endpoint |
| Locking someone out on purpose | Trusted devices skip the account limit |
| Forged client address to dodge IP address limits | `X-Forwarded-For` is only read from trusted proxies |
| Service token stolen | Gives read access to email addresses by account ID, and nothing else. Replace it by adding a new hash and removing the old one |
| Filling the demo database | Limits per IP address and in total, and a scheduled wipe |
| SQL injection | Parameterised queries only |
| Personal data in logs | Only fields ending in `_id` are exported with log messages |

## 9. Failure handling

| Failure | Effect | Response |
|---|---|---|
| Kafka unavailable | Transfers continue, notifications are delayed | Outbox builds up and is published on recovery |
| Notifications unavailable | Transfers continue | Consumer resumes from its last position |
| Notifications database unavailable | Notifications are delayed | Consumer retries the same event until the database returns |
| Ledger stops mid-transfer | Transaction rolls back | Client retries with the same key |
| Response lost after commit | Client does not know the result | Retry returns the saved response |
| Ledger or mail server unavailable to notifications | Emails are delayed | Try again with a growing gap for 24 hours |
| Postgres unavailable | Transfers stop | Return `503` with `Retry-After: 10`, client retries with the same key |
| One account receives too many payments | Payments to it are slower, and some are refused | Return `503` with `Retry-After: 1`, client retries with the same key |
| Breach check unavailable | Passwords are not checked against known breaches | Continue, because the length rule still applies |
| Other bank times out | Outcome unknown | Stay `PENDING` and check |

## 10. Monitoring

| Type | Used for | Kept in |
|---|---|---|
| Metrics | Spotting that something is wrong | Monitoring tools |
| Traces | Finding where a request was slow or failed | Monitoring tools |
| Logs | Seeing exactly what happened | Monitoring tools |
| Audit records | Proving who did what | Postgres |

The service sends metrics, traces and logs using OpenTelemetry. Each log line written during a request carries its trace ID, which links it to the rest of that request. User and account IDs go in logs, not metrics, because a separate metric for every user would be expensive to store.

Telemetry includes the service version, so a change can be matched to a release.

### Key signals

| Signal | Why it matters |
|---|---|
| Transfer rate, errors and latency | Health of the main user journey |
| Registration outcomes | Shows people unable to sign up |
| Notification emails sent, failed and given up on | Shows recipients not being told about payments |
| Emails sent and failed, by type | Shows sign-up and reset links not reaching people |
| Demos started and refused, by reason | Shows a full demo, or one address starting too many |
| Logins by outcome | A rise in failures suggests guessing. A fall in successes suggests a fault |
| Password resets by outcome | A spike suggests an attack on accounts or a login fault pushing people to reset |
| Age of oldest unpublished outbox event | Shows a stuck relay or Kafka outage |
| Events published and failed | Shows events that Kafka keeps refusing |
| Events moved to the dead-letter topic | Any value above zero needs a person to look |
| Kafka consumer lag | Shows notifications falling behind. The consumer reports its own lag, so this stops when the service does. In production it would be read from Kafka instead |
| Reconciliation differences | Any value above zero is an incident |
| Lock wait time and deadlocks | Shows contention on busy accounts |
| Age of oldest pending external transfer | Shows payments needing attention |

A trace follows each payment from the request to the email. The trace normally ends with the request, because the relay and the email sender run later on other threads. So its ID is stored with the work: on the outbox row, then in a Kafka header, then on the notification. Each step carries on that trace. A trace can therefore last for hours if an email is retried.

### Alerts

The alert rules are in [`grafana/alerts.yaml`](../grafana/alerts.yaml) and are loaded with the dashboard. Each one means that a person has something to do, and says what.

| Alert | Fires when |
|---|---|
| Transfer events are not being published | The oldest event has waited over a minute, for a minute |
| The ledger does not reconcile | Entries do not sum to zero, any cached balance is wrong, or old entries have changed |
| Transfer events were set aside | Anything reaches the dead-letter topic |
| Payment emails were given up on | Any email is abandoned |
| A service has stopped reporting, one rule for each service | No metrics for two minutes, for two more |

The last pair matters most. A service that is down sends no metrics, so without them every other alert would stay quiet at the worst moment. Counters for rare events start at zero, because a counter that first appears at 1 does not look like an increase.

Nobody is notified yet. That needs a contact point, which is set per environment.

### Health checks

Health and other management endpoints are served on their own port, 9080. The load balancer forwards only the main port, so they are never public, whatever the paths or access rules are. Endpoints other than health still need a login.

Liveness and readiness report on the instance itself and leave out shared dependencies such as Postgres. If liveness included Postgres, an outage would restart every healthy instance. If readiness included it, every instance would leave the load balancer together. Affected requests return `503` instead, and a separate alert covers the database.

## 11. Technology

| Need | Choice | Main alternative | Reason |
|---|---|---|---|
| Language | Java 25 | Kotlin | Long-term support, wide use |
| Framework | Spring Boot 4 | Quarkus | Most common in Java backend roles |
| Build | Gradle | Maven | Suits a repository with several services |
| Database | PostgreSQL | MongoDB | Transactions, row locks and constraints |
| Migrations | Flyway | Liquibase | Plain SQL files |
| Data access, ledger | `JdbcClient` | JPA/Hibernate | Keeps locking and transactions visible |
| Data access, notifications | JPA/Hibernate | `JdbcClient` | Simple inserts and lookups with no locking to control |
| Messaging | Kafka | SNS and SQS | Independent consumers and replay |
| Sessions | Postgres | Redis | Fast enough with one fewer system to run. Move if load tests show a need |
| Monitoring | OpenTelemetry, with Grafana locally | Datadog | Open standard that works with many vendors |
| Login | Built on Spring Security | Keycloak | Direct control over the login flows |
| Local email | Mailpit | A real mail provider | Catches every email, so nothing is sent by accident |
| Web server | Caddy | nginx | Gets and renews HTTPS certificates itself, with a short configuration |
| Local running | Docker Compose | Kubernetes | Simple, and enough for two services |
| Integration tests | Testcontainers | In-memory database | Tests real Postgres and Kafka behaviour |

## 12. Alternatives considered

**Separate accounts and transfers services.** Rejected. Moving money would span two databases and need a saga, with no scaling need to justify it.

**Publishing to Kafka directly from the transfer code.** Rejected. A crash between the commit and the publish would lose the event.

**Debezium reading the Postgres log instead of a relay.** Rejected for now. It publishes sooner and does not poll, but it is another system to run and monitor. A one-second delay is well within the 60-second target.

**SNS and SQS instead of Kafka.** A reasonable option, and simpler to operate at this scale. Kafka was chosen for replay and independent consumers, and to build experience with it. Throughput alone would not justify it.

**Keycloak for login.** The safer default for a production team. Login is built here to explore authentication security in depth.

**Signed access tokens (JWTs) for login.** Rejected. A signed token stays valid until it expires, so logging out could not take effect immediately. Checking each one against the database would remove its main benefit. JWTs may still suit third-party access later.

**Storing only a balance.** Rejected. It leaves no way to explain or check how the balance was reached.

## 13. Testing

- **Unit tests** for transfer rules and validation.
- **Integration tests** against real Postgres and Kafka. They share one Spring application and one set of containers. Only the database outage test gets its own, because it stops the database.
- **Concurrency tests** for simultaneous retries, overspending and opposing transfers.
- **Failure tests** that stop Kafka, or stop the relay between publishing and recording.
- **Security tests** for access to other users' accounts and use of cancelled sessions.
- **Load tests** at 230 transfers per second, including one busy account. They are run by hand, because timings from shared CI machines vary too much to pass or fail a build.

### Load test results

[`load-tests/payments.js`](../load-tests/payments.js) sends payments at a fixed rate, whether or not earlier ones have finished. A test that waits for each response would slow down with the server and hide the problem.

These ran for 30 seconds each, with the ledger, Postgres, Kafka and the test itself sharing one machine with 4 cores. They compare one case with another. They do not say what production would do.

| Payments | Per second | Median | 99% under | Result |
|---|---|---|---|---|
| Between random accounts | 230 | 5 ms | 15 ms | Meets the target |
| All to one account | 230 | 6 to 14 ms | 84 to 328 ms | Meets the target, but close to the limit. Three runs varied this much |
| Between random accounts | 460 | 13 ms | 153 ms | Meets the target |
| All to one account | 460 | 1.9 s | 3.1 s | Fails. About 250 per second complete |

Every payment that was sent succeeded, and the entries still summed to zero.

`bootRun` is not suitable for load tests. It limits Java's optimising compiler so that the application starts faster, and the busy account then failed even at 230 per second.

**One busy account used to slow everyone.** With one account sent 460 payments per second, 99% of payments between other accounts took under 2.6 s, against 9 ms without it. Payments waiting for the busy account were holding all 10 database connections.

[Limiting payments for each account](#internal-transfer) fixed that. The table above was measured before the limit. These runs were on a slower day for the same machine, so they are compared only with each other:

| One account sent 460 per second | No limit on waiting | 4 at once, waiting up to 250 ms |
|---|---|---|
| Payments to that account, 99% under | 2.7 s | 0.3 s |
| Payments to that account completed | About 230 per second | 155 to 185 per second |
| Payments to that account refused | None | 61% to 66% |

Meanwhile, 99% of payments between other accounts took under 35 ms.

Fewer payments complete because refusing the rest also takes work. With the limit on but a wait long enough that nothing was refused, about 230 per second completed again.

At 230 per second to one account, that day's machine could not quite keep up. Without the limit, 99% took under 3.3 s. With it, 99% took under 0.3 s and between 2% and 20% were refused.

**Making the busy account faster.** The results above are from before the lock was [held for less time](#internal-transfer). That change cut the round trips made while holding it from 9 to 4. These runs alternated between the old and new versions, twice each:

| | Before | After |
|---|---|---|
| Most payments one account completed per second, with none refused | 211 and 234 | 344 and 356 |
| Accepted when one account was sent 230 per second | 60% and 93% | 97% and 100% |
| Accepted when one account was sent 460 per second | 40% and 43% | 58% and 62% |
| Random accounts at 230 per second, 99% under | 37 and 41 ms | 19 and 22 ms |

To go much further, **split a busy account's balance** over several rows. This raises the limit most, but complicates every balance check. It is only worth it for an account that is known to need it.

A larger connection pool would not help. More payments would wait for the same lock.

## 14. Delivery plan

| Milestone | Outcome |
|---|---|
| 1. Foundation | Service runs locally with Postgres, migrations, tests and CI |
| 2. Login | Register, log in, log out and log out everywhere |
| 3. Accounts and transfers | Safe transfers, history and reconciliation |
| 4. Events | Outbox, Kafka and notifications |
| 5. Operations | Dashboards, alerts and load test results |
| 6. External transfers | Simulated bank with timeouts and reversals |

## 15. Open questions

1. How does a sender find a recipient: email, phone number or account number?
2. When should `entries` be partitioned, and by what?
3. What transfer limits apply per payment and per day?
