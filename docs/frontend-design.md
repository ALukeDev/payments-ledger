# Payments Ledger: Front-End Design

| | |
|---|---|
| **Author** | Andrew Luke |
| **Status** | Draft |
| **Last updated** | 2026-12-31 |

## 1. Summary

The front end is a whimsical interface on a bank that behaves like a real one. It has two views of the same accounts:

- **The book** is a fast, conventional 2D interface. Every task can be done here.
- **The vaults** are an optional 3D mode, where each account is a vault and its balance is a pile of treasure.

The front end is built alongside the backend from a shared API contract. The backend design is in [design.md](design.md).

### Principles

1. **Never mislead someone about their money.** Animation may be playful or early. Words and numbers state only what the server has confirmed.
2. **The 3D view is never the only way in.** It displays payments and holds no payment logic.
3. **The backend enforces the rules.** The front end explains them.

### Audience

The project is a portfolio piece, so the first real user is an interviewer with about two minutes. The product is designed as if for bank customers. The administrator audit view is not part of this design.

## 2. Scope

### First version

- Register, log in and log out
- The book: accounts, balances, history and sending money
- The vaults: hall, one basic vault, treasure pile and dwarfs carrying payments
- Public demo
- British English, built so that other languages can be added

### Later

- More account types, such as a silver account
- Arranged overdrafts
- A troll that carries very large payments
- Passkeys
- Push notifications when the site is closed
- Read-only vaults for accounts at other banks, using a provider's test banks

### Out of scope

- ISAs, which bring tax rules and allowances
- Credit accounts, which need statements, interest and credit checks
- A third, "2.5D" view
- Walking freely around the 3D world

## 3. Experience

### Structure

| Place | Book | Vaults |
|---|---|---|
| Entrance | Login and demo button | Same page |
| Accounts | List with names and balances | Hall of vault doors |
| One account | Balance, history and send form | Inside the vault, with the pile and send form |

The book opens first. The 3D mode downloads in the background and is offered once it is ready. A browser that cannot show 3D is not offered it. If such a browser opens the address of a vault anyway, the page says so and still shows the doors and balances as text.

### The hall

The hall works like a level select in a game. The camera is fixed, and the user moves between doors and picks one. This avoids movement controls and lets each door be an ordinary button.

A door is opened by pressing it in the scene, or by the link below it with the account's name and balance. The links are ordinary links, so they work from the keyboard, in a new tab and with a screen reader. When there are more doors than fit, the links scroll and the camera slides along with them. The last doorway is still blocked with rubble, and leads to opening an account.

Walking through a door takes a little over a second. The page moves on after that time whether or not the scene kept up, so a slow device never traps the user.

The door and room are chosen by account type, so a new type needs new artwork but no new screens. The interface never makes withdrawing harder than the account's rules do.

### The pile

- The pile suggests the balance and does not count it. It grows quickly at first and slowly later, so that £50 and £5,000 both look different from nothing.
- Two chests are always in the room. The first fills between £100 and £1,000, and the second between £1,000 and £10,000. Gems appear one at a time from £2,400. Nothing large appears or vanishes at a threshold, because a chest that vanished after a small payment would look like a large loss.
- When no dwarf is carrying anything, an empty floor always means a balance of zero. Any money at all shows at least one coin.
- The exact balance is always shown as text.

### Overdrafts

Overdrafts are designed for and built later.

- Borrowed money must visibly come from the bank, such as gold taken from the vault's walls. It is never shown as part of the user's pile.
- Before a payment uses the overdraft, the form says so, for example "This will use £50.00 of your overdraft".
- Messages about borrowing stay plain, because debt is not funny for someone who is struggling.

### The look of the vaults

The vaults are cut like gems: flat facets, purple stone, orange timber and bright gold, with no surface textures. The gold is the strongest colour in the room. The book and the vaults share their lettering and their gold.

All shapes are made in code, so there are no model files to download. The colours are in `materials.ts` for the scene and in `vaults.css` for the page around it.

### The dwarfs

The vault is a glimpse of the bank at work. The front door is the user's. Dwarfs come and go through a tunnel at the back, so money moves whether or not anyone is looking.

Dwarfs appear only to carry a payment, then leave. A quiet vault holds just the pile. Seeing someone else's payment arrive is a rare surprise, because the pile is the main feature. Payments are never replayed later.

What a dwarf carries suggests the size of the payment. It is never an exact count, and the exact amount is always shown as text.

| Payment | Load |
|---|---|
| Up to £10 | One coin, in his hand |
| Up to £100 | A bag |
| Up to £1,000 | A wheelbarrow, filled with a shovel |
| Over £1,000 | A chest on a cart |

### Sending from the vault

#### The first version (built)

Each vault has "Pay someone" and "Move money". They open the same forms as the book, with this account already chosen, so the checks and the handling of lost replies exist once.

When the bank confirms, the user returns to the vault. The new balance shows at once, with a message saying what was sent. The dwarf fills his load, the pile shrinks as he lifts it, and he leaves through the tunnel. The walk takes about seven seconds and can be skipped.

- A refused or unknown payment shows the same message as in the book, and no dwarf. He only ever shows money that has moved.
- The confirmed payment is kept in memory and used once. Refreshing, going back or visiting the vault again never shows it a second time.
- With reduced motion, there is no dwarf. The pile, the balance and the message are already up to date.
- Loads appear in the barrow or chest at once. There is no shovel yet.

#### The full version

A dwarf waits by the pile while the send form is open.

| Moment | Scene | Balance | Message |
|---|---|---|---|
| Amount entered | Gathers a load of about that size, then waits | Unchanged | "Ready to send £50.00" |
| Amount changed | Adds more, puts some back or switches to a different load | Unchanged | The new amount |
| More than the balance | Scrapes the floor bare, then turns and shrugs | Unchanged | "You don't have enough money" |
| Form closed | Puts it all back and leaves | Unchanged | None |
| Send pressed | Sets off for the tunnel | Unchanged | "Sending £50.00" |
| Confirmed | Leaves through the tunnel | Updated | "Sent" |
| Rejected | Comes back and returns it to the pile | Unchanged | The reason |
| Unknown | Waits in the tunnel | Unchanged | "Checking your payment. You don't need to send it again" |

- Gathering starts after a short pause in typing, so typing 500 does not load 5, then 50, then 500.
- Send never waits for the dwarf. If it is pressed early, the request goes at once and he catches up.

### Payments already under way

Other payments, such as money arriving or a payment sent from the book, start their scene at the moment the payment was made. Larger loads take longer to gather, so their scenes last longer.

If the user opens the vault during a scene, they join it part-way through. The position is worked out from the time since the payment, not from when the page loaded, so refreshing does not restart it. The server's clock is used, because the clock on a device can be wrong. Once the scene's length has passed, the payment is simply part of the pile.

- The pile starts without the loads still being carried in, and never below empty. It always ends at the current balance.
- A payment loaded by the dwarf in this vault is remembered by the tab, so a refresh does not show it being gathered again.

### Moving around the pile

Dwarfs follow fixed routes and do not navigate freely.

- There are five places to work around the pile, each with its own route, so at most five dwarfs appear. Further payments go straight into the pile.
- Traffic is one-way, with separate tracks in and out of the tunnel.
- Routes are spaced so that dwarfs never need to react to each other.

### The look of the book

The book is a medieval manuscript: ledger columns on aged parchment, brown-black ink and red headings.

- **Medieval lettering** (Grenze Gotisch) is for headings only. Everything else, including every amount, name and warning, uses a plainer matching font (Grenze).
- **The fonts are files on this site.** Both are under the SIL Open Font License, which allows this, and their licences sit beside them. No other site is told who visits.
- **The painted first letter** of a page's title is styling on a whole word, so it works for any account name and a screen reader reads the word normally.
- **The margins are plain for now.** A painted vine was tried and left out, because a repeating pattern looked printed and too busy. A better drawing can be added later without changing the pages.
- **Text stays off the dark edges of the paper,** where its contrast would be too low.
- **An error** has a double border and a success has a thick edge, so colour is not the only difference.

### Logging in and out

- Pages that need a login first ask the service who is logged in. A `401` sends the user to the login page. Any other failure offers to try again, and never shows the login page, because the user may still be logged in.
- The session cookie is `HttpOnly`, so only the service can end a session. If logging out fails, the page says the user is still logged in. A `401` while logging out counts as logged out, because the session has already ended.
- "Log out on every device" ends every session, including this one, and says so.
- Mocks set the CSRF cookie and reject a request without the matching header, as the service does. Otherwise a missing header would only show up against the real service.

### Sign-up

The page reached from the emailed link asks for a name and password. The link's token is removed from the address bar once it is read.

| Reply | Keep | Clear | Message |
|---|---|---|---|
| `password_breached` | Name and link | Password | The password has appeared in a data breach. Focus moves to the password |
| `registration_link_invalid` | Nothing | Password and link | The link has expired or been used, with options to request a new one or log in |
| No reply | Everything, in memory only | Nothing | The account may not have been created. Try again |
| `registration_link_invalid` after no reply | Nothing | Password and link | The account may already be set up. Try logging in |

The last row matters because the first attempt may have worked with only its reply lost. The link works once, so trying again cannot create a second account. The page cannot offer to resend a link itself, because it knows the token and not the email address.

### Asking for a link

The service accepts a request without saying whether an email was sent. It sends nothing if a link was requested in the last minute, or if a reset was requested for an address with no account. The pages therefore say where to look and never that an email was sent. The reset page says "if" the address has an account, and suggests waiting a minute before asking again.

### Password reset

The login page links to a page that asks for an email address. The page reached from the emailed link asks only for a new password. It reads and removes the token in the same way as sign-up.

| Reply | Clear | Message |
|---|---|---|
| Success | Password and link | The password has changed and every device has been logged out. Log in with the new password |
| `password_breached` | Password | The password has appeared in a data breach. Focus moves to the password |
| `password_reset_link_invalid` | Password and link | The link has expired or been used, with options to request a new one or log in |
| No reply | Nothing | The password may not have changed. Try again |
| `password_reset_link_invalid` after no reply | Password and link | The password may already have changed. Try the new password entered first, or request a new link |

In the last row, the first attempt may have worked, or it may have failed and the link has since expired or been replaced. The page cannot tell which, so it offers a next step for both. It names the password entered first because the field can be edited between attempts, and a later password was never accepted.

The field stays editable after no reply. The user may have noticed a mistake, and if the first attempt failed, the corrected password is the right one to send.

Sign-up and reset share the code that reads the token and the password field. Each page handles its own replies, because the same reply means something different on each.

### The accounts page

The page lists each account's name and balance, and is refreshed when it is opened and when the user returns to the tab.

| Situation | Behaviour |
|---|---|
| First load fails | Says the accounts could not be loaded, with Try again. Never shown as having no accounts |
| Refresh fails | Keeps the last balances and says they may be out of date |
| `401` | Goes to the login page |

- **Failed reads are not retried silently.** The user is told at once and chooses when to try again.
- **Nothing refreshes unless the user does something.** Polling, and refreshing when the connection returns, would keep an abandoned session alive. They wait until the service can tell background requests apart (section 5).
- **Fetched data lives only as long as the signed-in pages.** Logging out discards it, so the next person on the device cannot see it.
- **Changes in another tab.** Tabs share one session. A tab that logs in, logs out or resets a password tells the others, and each asks the service who is logged in. A tab whose user has changed starts again with nothing kept from the last one. Messages stored in the tab's history, such as "Holiday is open", show only to the user they were written for. The message between tabs only says that something changed, so a tab never trusts another about who the user is.

### The account page

The page shows the name, balance and history of one account. It loads, fails and refreshes in the same way as the list of accounts.

- **Direction** is shown by a plus or minus sign and by words, such as "Payment sent".
- **Columns** for money out and money in appear on a wide screen, as in a ledger. A narrow screen shows a plain list. Both are the same list, placed differently, so a screen reader hears the same thing. The column headings are hidden from screen readers, because each entry already says its direction.
- **Paying someone and moving money** start from here as well as from the list of accounts.
- **Who was paid** is shown for payments to someone else, as "Payment to Grace Hopper". It is the name the user typed. Money received does not say who sent it.
- **Older entries** are added below the ones on screen, and focus moves to the first of them. Otherwise a keyboard user would lose their place when the button disappears at the end of the history. If they cannot be loaded, the entries on screen stay.
- **A kind of entry the page does not know** is listed as "Other" with its amount. A tab opened before a release may meet one.
- **An account that is missing or belongs to someone else** gets the same message, because the service does not say which.

### Opening an account

The user must choose a name. Opening an account has no idempotency key, so trying again after no reply could open a second one. The page therefore does not offer to try again. It says the account may already be open and sends the user to their accounts to check.

### Adding test money

A new account has no money, so nothing else can be tried until some is added. Each account page has an "Add test money" button, for up to £10,000 at a time.

- **No reply.** Adding money has no idempotency key, so trying again could add it twice. As when opening an account, the page does not offer to try again. It sends the user to the account's history to check.
- **Where it is turned off,** the endpoint does not exist. The button still shows, and the page says test money is not available. Every place the site is meant to run has it turned on, so the service does not have a setting to report this.

## 4. Sending a payment safely

The browser creates the idempotency key. **A key belongs to one intended payment, not to a page visit.**

1. The user confirms the payment.
2. The key and payment details are saved together in `sessionStorage`, before the request is sent.
3. The request is sent. Send is disabled while it is in progress.
4. On a definite answer, the saved payment is removed. Trying again after a rejection is a new payment with a new key.
5. With no answer, or a `5xx`, the payment is kept and retried with the same key and a growing delay.
6. If the user refreshes, or leaves and comes back, the saved payment is found and checked before another can be sent.

| Case | Behaviour |
|---|---|
| Session expired during a retry | Keep the payment, ask the user to log in, then retry with the same key |
| The backend asks for the password again | Nothing was sent, so remove the saved payment and ask. Once the password is accepted, save it again and send it with the same key |
| A different user logs in | Discard the saved payment without sending it |
| User logs out with a payment unresolved | Warn them, then clear it |
| Tab closed with a payment unresolved | The saved payment is lost. History shows whether it was sent |

**Retry limit.** The backend deletes idempotency keys after 24 hours. Retrying after that could pay twice, for example when a laptop wakes after a weekend. The creation time is saved with the payment, and the front end stops retrying after 12 hours. It then sends the user to their history to check.

**What counts as a definite answer.** `401`, `403` and `429` do not say what happened to the payment, so it is kept. Not having enough money is always definite, because the backend stores that answer against the key. Any other rejection is definite only on the first attempt. After a lost reply, a rejection may be about the repeat and not the payment, so the page says it cannot tell and sends the user to their history.

**Timing.** An attempt with no reply after 15 seconds counts as no answer. Repeats wait 1, 2, 4, 8 and 15 seconds, then stop until the user asks to check again. Asking again uses the same key.

**If the payment cannot be saved,** for example because the browser's storage is full, it is not sent. A refresh would otherwise lose the only record of the key.

**Amounts** are read as text and turned into pence without decimal arithmetic. Anything with more than two decimal places is refused, not rounded.

**Who can be paid.** There are two pages with the same steps after the form. One moves money between the user's own accounts, chosen from a list. The other pays someone by name, sort code and account number.

1. The page checks the form of the numbers, then asks the backend to find the account and check the name.
2. The user sees each detail on its own line and whether the name matches, then confirms.
3. The payment is sent as above. The backend asks for the password if the user has not paid this account before.

- **A name that does not match** is a clear warning, the button says "Send anyway", and "Change" is the first and more prominent choice. People use short and former names, so it does not stop the payment.
- **The name shown is always the one the user typed.** The backend never says what the real one is.
- **The user's own accounts are refused here** before asking the backend, and the page points to moving money instead.
- **No reply to the check** says that nothing has been sent, which is certain because the payment has not started.

Each account's page shows its own sort code and account number, so that the user can give them to someone.

## 5. API contract

One OpenAPI file, [`api/openapi.yaml`](../api/openapi.yaml), describes every endpoint. It starts by recording the endpoints that already exist. From then on, changes are agreed in the file before the code is written. Paths in the file sit under `/api`, which the service adds to every path it serves.

| Check | Catches |
|---|---|
| TypeScript types generated from the contract | Front-end code using a field that was renamed or removed |
| Mocks typed from the contract | Mocks that no longer match the service |
| CI compares the contract with the branch being merged into, using oasdiff | Breaking changes |

Backend tests that compare real responses with the contract were considered and left out. With one developer changing both sides in the same pull request, an unagreed Java change is unlikely, and review catches it. They are worth adding if a second team or client starts depending on the API.

Accounts return `name`, which tells several accounts apart, and `availableBalance` and `overdraftLimit`, so that screens do not assume the balance is what can be spent. The limit is zero until overdrafts are built. A name is optional when opening an account, and the service uses "Current account" if none is sent.

Tabs opened before a release keep running the old front end. Breaking changes are therefore made in three steps: add the new field, move every user of the old one, then remove it.

The CI check changes two of oasdiff's defaults, in [`api/oasdiff-severity.txt`](../api/oasdiff-severity.txt):

| Change | Result | Reason |
|---|---|---|
| Removing an optional field from a response | Fails | An old tab may still read it. By default this is not reported |
| Adding a value to a list in a response, such as an error code | Warns | An unknown error code already gets a general message, so this is safe there. A new kind of account or payment needs a person to check that an old tab copes |

The last of the three steps is meant to fail the check. The agreed removal is then listed in a file passed to oasdiff as `--err-ignore`, so the exception is reviewed in the same pull request. That file is added when it is first needed.

The check compares contracts only. It does not show that the service follows the contract.

### Backend changes needed

| Change | Reason |
|---|---|
| A way to mark background requests so that they do not extend the session | Keeps the 15-minute limit working |
| `/api` prefix | One origin for the site and API |
| Stream of account changes | Live updates, in milestone 4 |

## 6. Security

| Threat | Control |
|---|---|
| Malicious script in the page | Content Security Policy, set by the web server and checked in the container test, no raw HTML, few and pinned dependencies, no third-party scripts |
| A script that gets in and sends money | Step-up authentication, transfer limits and payment alerts |
| Another site sending requests as the user | `SameSite=Strict` cookie and CSRF token, both already in the ledger service |
| Someone using an unlocked device | Inactivity limit and step-up authentication |
| Sign-up or reset token left in browser history | Removed from the address bar as soon as it is read |

`HttpOnly` stops a script reading the session cookie. It does not stop a script in the page making requests with it, which is why the second row matters.

**One origin.** The site and API share an origin, with the API under `/api`. The development server forwards `/api` to the ledger service. No cross-origin access is needed.

**Step-up authentication.** Paying someone new, making a large payment and changing an email address or password all need fresh proof of identity, which lasts about five minutes. The backend enforces this, so far for paying someone new. Passwords are used first. Passkeys are preferred later, because a script in the page cannot copy one.

**Background activity.** Automatic refreshes never extend the session. Otherwise an abandoned device would stay logged in.

## 7. Accessibility

The target is WCAG 2.2 AA.

- The book supports every task by keyboard and screen reader.
- Payment states are announced through a live region, because the page does not reload.
- In the vaults, controls and text are HTML placed over the scene. The scene itself is hidden from screen readers.
- The reduced motion setting on the user's device is followed automatically. Dwarfs and loads fade in and out instead of walking, and the camera does not move. The same choice is in the app's settings.
- Colour is never the only sign of money in or out.

## 8. Localisation

Only British English ships at first. The structure supports more.

- **Text** is in translation files. Error `code` values from the API map to translated messages.
- **Money** is sent as whole pence with a currency code, and formatted by the browser.
- **Currency and format are separate.** Currency comes from the account. Number and date format come from the user's language setting, which defaults to the browser's.
- **Amounts typed by the user** are converted directly to pence without decimal arithmetic. Ambiguous input is rejected. The confirmation screen shows the amount as understood.
- **Times** are stored in UTC and shown in the user's time zone.
- **Pseudo-localisation**, which swaps text for longer accented versions, is used in tests to find missed text and layouts that break.

## 9. Performance and live data

### 3D

- Nothing is drawn while the scene is still or the tab is hidden.
- However many accounts there are, the hall uses at most five torch lights and one door light. Each light makes every pixel more expensive to draw.
- The 3D code is a separate download of about 250 kB compressed. Pages of the book do not wait for it.
- Frame times are measured while something moves. If 30 frames in a row average under 25 a second, quality drops a step: first resolution, then shadows. It stays there until the page is reloaded.
- If the lowest quality is still slow, the user is offered the book.

### Live updates

Polling every second with 200,000 people online would create 200,000 requests per second, almost all with no news.

1. **First:** refresh when the user returns to the tab, plus a slow poll while it is visible.
2. **From milestone 4:** server-sent events, driven by Kafka.

An event says only that an account changed. The front end then fetches the current state, so lost or repeated events do no harm.

### History

- Newest first, 50 at a time, using the last entry's ID as the cursor. Entry IDs are UUIDv7, which sort by creation time.
- A "Show more" button loads older entries. It is easier to use by keyboard than infinite scroll and keeps the user's place.
- Entries that arrive while the user is scrolled down are announced as "1 new payment" and do not move the list. This comes with live updates.

## 10. Public demo

"Try the demo" creates a temporary, private user with sample accounts and history.

- The login page asks `GET /site` whether this is the demo. If it is, the page offers only the demo, because nobody there has a password. If the question fails, the page offers login as usual.
- "Pay someone" offers to fill in the made-up person's details, which a visitor could not otherwise know.
- The page says that a demo ends at logout or after 15 minutes without activity, because there is no way back in.
- The demo has its own deployment and database, which is wiped on a schedule. Entries are never deleted individually.
- Demo users are limited by IP address and in total.
- Email sign-up is turned off, so the site cannot be used to send spam.
- Every page states that the bank is fictional.

## 11. Testing

Most rules are tested without a browser, because those tests are fast and reliable. Five journeys run in a real browser:

1. Start the demo and reach an account.
2. Register from an emailed link and log in.
3. Send money and see the balance and history change.
4. Lose the reply to a payment, retry, and confirm that money moved once.
5. Log out and confirm that the account can no longer be seen.

They run in Chromium, Firefox and WebKit, the engine behind Safari. WebKit is close to Safari but not identical, so Safari is also checked by hand before major releases. Automated accessibility checks run during each journey, and journey 3 is repeated using only the keyboard.

## 12. Monitoring and release

| Signal | Why it matters |
|---|---|
| JavaScript errors, by browser and release | Shows a fault in one browser |
| Payments confirmed on screen compared with requests received, by browser | Shows a broken Send button, which the backend cannot see |
| Loading time and response to taps | Shows a slow site |
| 3D frame rate and how often quality drops | Shows devices that struggle |

Front-end monitoring never includes balances, names or payment details. Consent is requested where the law requires it.

When a release causes harm, the first step is to return to the previous version. Finding the cause comes afterwards. Earlier versions are kept ready for this.

## 13. Technology (proposed)

| Need | Choice | Reason |
|---|---|---|
| Interface | React and TypeScript | Widely used, and types catch contract changes |
| Build | Vite | Simple and fast. The sign-up link already uses its default port |
| 3D | Three.js with React Three Fiber | Lets the scene share state with the rest of the app |
| Page addresses | React Router | The sign-up link needs its own page |
| Text | react-i18next | Keeps text in translation files |
| Server data | TanStack Query | Handles caching, stale data and refresh on return |
| Contract types | openapi-typescript | Generates types without adding code to the site |
| Mocks | Mock Service Worker | The app makes real requests, which are answered in the browser |
| Tests | Vitest and Playwright | Fast rule tests, and all three browser engines |

TanStack Query's automatic retries are turned off. Payments follow section 4.

## 14. Delivery plan

| Step | Outcome | Backend |
|---|---|---|
| 1. Sign-up | Request a link, then choose a name and password | Already built |
| 2. Login | Log in, log out, log out everywhere and reset a forgotten password | Already built |
| 3. The book | Accounts, history, safe payments and step-up prompt | Built |
| 4. The vaults | Hall, pile and a dwarf carrying payments out (built), then loads gathered while the form is filled in | Nothing further |
| 5. Live updates | Server-sent events | Milestone 4 |
| 6. Demo | Demo users (built), then hosted and monitored | Built |

Step 1 fixes a gap that exists today: sign-up emails link to a page that has not been built. It also proves the contract, generated types, tests and CI on something small.

Steps 1 to 3 were built with plain placeholder styling. The book was restyled afterwards, in one change, which was possible because colours, spacing and fonts are named values.

## 15. Open questions

1. What is the product called?
2. What counts as a large payment?
3. How does the vault show borrowed money, and where does the account page show `availableBalance`?
4. How long do the shortest and longest scenes last?
5. Which service provides the live updates, and how does an event reach the instance holding the user's connection?
6. Where is the demo hosted, and how often is it wiped?
