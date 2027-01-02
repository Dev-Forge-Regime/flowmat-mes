# ADR-003: Who is working at a shared terminal

Date: 2027-01-02. Status: **Proposed.** No code yet. The [questions](#questions-for-the-owner) at the end come before any.

## Background

A terminal on the floor stays signed in to FlowMat with one account, and several people use it. Every record then carries that account ([benchmark](../benchmark.md#order-of-work), item 7: "each record says who did it"). Signing in and out with a password for each press is too slow, so people do not.

What holds today and stays true: this service has no accounts (ADR-001). FlowMat answers, for each request, who is signed in and what they may do.

## Decisions

### 1. The account gives the rights, the operator gives the name

- The **account** is who is signed in to FlowMat at the terminal. It decides what may be done, as now.
- The **operator** is who stands there. They pick their name and enter a PIN. **A PIN never adds a right.** It is not a sign-in, and FlowMat never hears of it.

An owner marks an account as a **terminal** of a project. For a terminal this service allows less than for the same account elsewhere, and checks it in the service, not only on the screen:

| At a terminal | |
|---|---|
| With an operator | Start, pause, quantities and finish; step checks; stops of machines; reporting a problem |
| Without one | Reading today's jobs and instructions |
| Never, whoever the operator is | Wages, attendance, days off and their reasons, anyone's shifts; routings, standards, reasons, equipment settings; correcting, reopening or cancelling; approving; closing a nonconformity; setting PINs |

A press needs all three: the account may write, the action is on the list, and the **operator may write in this project on their own account**. So a viewer's PIN does not let them record, and the PIN of someone who left the project stops with their membership.

The project's owner cannot be marked as a terminal, and the guide will say to use an account made for the purpose with the editor role.

### 2. Records name both

- The columns that exist (`user_id`, `started_by` and so on) keep the account. They are what FlowMat vouched for.
- A new, nullable `operator_id` stands beside them on presses, check results, stops and reported problems. It is set only by the service, after a PIN. A request cannot state it.
- Screens show "이영희 (단말 1라인)". Without an operator they show the account, as now.
- What is counted for a person uses the operator when there is one, such as [whose shifts a pause counts in](../jobs.md#which-hours-count).

### 3. A PIN opens a pass, and the pass goes with the press

1. The terminal sends the operator's id and PIN. The service answers with a **pass**: a long random value, of which it stores only a hash.
2. The pass belongs to one operator, one account and one project. It is worth nothing without that account's sign-in.
3. It ends after 10 minutes without a press, after 12 hours at most, when another operator takes over, and when the PIN is changed or taken away.
4. Each press carries the pass. The PIN itself is sent once and never kept on the terminal.

### 4. How PINs are kept, changed and taken away

- Six digits. Simple runs such as `123456` and `000000` are refused.
- **Set and changed only by the person, signed in with their own account**, such as on their phone at `/mes/`. Not at a terminal, and not with the old PIN alone.
- **Taken away by the owner,** who can neither see nor choose one. The person sets a new one.
- Stored as a slow salted hash (Argon2id) over a keyed hash, with the key in the service's settings. **The key matters more than the hash:** six digits are only a million guesses, which a stolen back-up would give up within days at most. The key is not in the database or its back-up. Losing it means that everyone sets a new PIN.
- Never written to a log or an answer. A wrong PIN, a person without one and a locked person get the same answer at the terminal.

### 5. Limits on tries

| Limit | Then |
|---|---|
| 5 wrong tries for a person in a row | That person's PIN rests for 15 minutes; after the third rest in a day, until they set a new one |
| 20 wrong tries at an account in an hour | No PIN is taken there for an hour. This stops trying one PIN on every name |

Tries are counted in the database under a lock, so a restart or two requests at once do not give more. The person sees failed tries when they sign in themselves.

Anyone at a terminal can lock a colleague's PIN by typing nonsense. The colleague can still sign in themselves, and the second limit keeps it from spreading.

### 6. When there is no connection

- **A new operator cannot be confirmed without an answer from the service.** The terminal says so and does not take a name on trust.
- The operator confirmed before may still press. As now, each step keeps one press on the device until it is answered.
- A kept press belongs to the operator who made it, and stays theirs when the person changes. The next operator sees whose it is and cannot send it under that name.
- When the connection is back, it goes after its operator enters their PIN again. Or someone else sends it under **their own** name after the question the screen asks today. Nothing goes by itself.
- Changing the operator ends the pass on the device at once, and in the service as soon as it answers; until then the 10 minutes run.

### 7. People who sign in themselves

Nothing changes: no PIN, no pass, no `operator_id`, the same rights and the same records. An account that is not marked as a terminal is not asked for an operator.

## The worst a PIN can do

| What happens | At worst | What remains |
|---|---|---|
| Guessed or looked over the shoulder | False presses under another's name, at a terminal that is signed in | The record also names the account and the time; the foreman corrects, and the person changes the PIN |
| Shared among colleagues | The same, with their consent. **The name is then no proof.** | No design with a PIN prevents it. Do not pay or punish by it alone |
| Used from elsewhere | Nothing: it needs the terminal's sign-in | |
| Used to read something | Nothing: a PIN opens no page | |
| The database is stolen | Hashes that cannot be tried without the key | Change the key if the machine was taken too |

**One gap this service cannot close:** the terminal's account is an ordinary editor in FlowMat. Someone who opens FlowMat's own screens in the terminal's browser has an editor's rights there. Only FlowMat can limit an account to the floor. Until it does, lock the terminal's browser to `/mes/` and give the account only the projects it needs.

## The smallest first step

1. Mark a terminal; set, change and take away a PIN; passes and both limits.
2. `operator_id` on **job presses only**, and its name on the board.
3. The short list of section 1 enforced for terminals.

Then step checks, stops and reported problems. It is done when two people take turns on one tablet, each press names the right one, and a third person's wrong tries change nothing.

Not in it: badges, clocking in, and anything in FlowMat.

## Alternatives

- **Pick a name without a PIN.** Much smaller and honest if shown as "said to be". Enough where nobody has a reason to lie. It is the first question below.
- **A badge instead of a PIN.** Most readers type the badge's number like a keyboard. A number can be copied and is no secret, so a badge replaces picking the name, not the PIN.
- **FlowMat signs people in by PIN** and gives a token that is good for the floor only. Better in the end: real rights for each person, and it closes the gap above. But FlowMat and its token rules change for every product. Passes here do not stand in its way.
- **Rights from the operator.** Rejected: six digits would then open whatever a foreman may do.

## Questions for the owner

1. **Is a picked name enough, or must it be proved?** A PIN costs a few seconds at each change and someone to look after it.
2. **May people clock in at a terminal with a PIN?** Pay follows attendance, and a colleague with the PIN could do it for them. This proposal says no.
3. **Does everyone on the floor have a FlowMat account and a way to sign in once to set a PIN?** If not, either the foreman hands out a one-time code, or picking a name is the better first step.
4. **Should FlowMat get an account that is good for the floor only?** That decides how long the gap above stays open.
5. Are 10 minutes and 6 digits right for your floor? Gloves and a noisy line speak for fewer digits; 4 digits with the same limits would still hold against guessing at the terminal.
