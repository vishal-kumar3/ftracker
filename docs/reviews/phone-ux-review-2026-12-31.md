# Ftracker phone app: user walkthrough, 31 Dec 2026

**How it was tested:** Ftracker Dev (debug build) on a Moto G96, wiped first, with three made-up accounts (Salary, Savings, one credit card) and fake bank alerts. The release app was not used. All names and amounts below are fake. UI and UX only; no causes or code are discussed.

## Summary

The app looks polished, and the basics (onboarding, capture, approving, adding cash) work. The trouble is in three places:

1. **Getting back to Home.** The Home tab often does not take you Home.
2. **Self-transfers.** Only the easiest case is recognised, and even then the screen barely says so.
3. **Numbers that disagree.** Different screens tell different stories about the same money, which is the hardest problem to forgive in a finance app.

## Your three points

### A. Cards swipe only when you start on the card (confirmed)

| Where the swipe started | Result |
| --- | --- |
| On the centre card | Moves |
| Empty space beside the card | Nothing |
| On the half-visible next or previous card | Nothing |
| Dots, amount or text below the cards | Nothing |

On a 1080 px wide screen, only about the middle 580 px responds. Tapping the half-visible card also does nothing.

**Expected:** the whole width of the card strip swipes, and tapping the left or right edge goes to the previous or next card. Swiping on the amount area below could move cards too.

### B. No way from Inbox back to Home (confirmed, and wider than Inbox)

The Home tab reopens whatever was last shown "inside" Home instead of Home itself.

| What I did | What tapping **Home** did |
| --- | --- |
| Opened Inbox from Home's "4 to check" row | Nothing; stayed on Inbox |
| Then went to Spends and tapped Home | Returned to Inbox |
| Used the search icon on Home | Returned to Spends |
| Opened an account from Home | Nothing |
| Left an account open, visited other tabs | Returned to that account's settings tab |
| Opened Settings from Home | Nothing |

Android Back gets you out. Opening Inbox from the bottom tab works normally.

**Expected:** Home always shows Home. Tapping the tab you are already on returns to its first screen.

### C. Self-transfers counted as spend

Salary (₹80,000) was correctly treated as money in, not spend.

| Transfer from Salary account | Treated as |
| --- | --- |
| ₹20,000, both banks alert with the **same** reference number | Own transfer (correct) |
| ₹15,000 to my own UPI ID | **Spend** |
| ₹12,000 to "A/c XX4321", which is my added Savings account | **Spend** |
| ₹7,000, both banks alert but with **different** reference numbers | **Spend** on the sending side |
| ₹5,000 to the same name, right after I had marked the ₹7,000 as my own | **Spend** (nothing was learned) |

"Spend" here means it waited in Inbox labelled as spending, and approving it would raise the month's total.

Fixing one by hand takes Edit → Kind of money → Moved to my own account → Save → Save and approve.

**Expected:**
- A "My own transfer" button right on the Inbox card, next to the categories.
- A "This is me" choice when naming a UPI ID (today it offers only merchants or a new name).
- Alerts naming one of my account numbers are recognised automatically.
- "Always treat payments to this as my transfer" after the first correction.

## Other problems

### Wrong or contradictory information

| # | Where | Expected | What happened |
| --- | --- | --- | --- |
| 1 | Savings → In and out | ₹20,000 shown as coming in | **Money in ₹0.00, Moved ₹0.00** |
| 2 | Salary → In and out | ₹999 under Card bills paid | **₹0.00**, although the entry is marked "Card bill payment" and "Adds up" subtracts it |
| 3 | Month insights, light theme | The month total | **The big amount is invisible** (cream on cream). Fine in dark theme |
| 4 | Home, month page | Something about the month | "Available ₹99,200" under the month total. It is card credit, but does not say so |
| 5 | Month insights → Adds up | "Money out of your accounts" matches bank debits | ₹2,998, which includes a ₹999 purchase made on the credit card. Own transfers are not listed at all |
| 6 | Month insights → What changed | All merchants, or "see all" | Only Amazon and Unknown. Swiggy ₹450 is missing |
| 7 | Month insights | "No November data yet" | "₹1,800 more than November, ₹0/day" |
| 8 | Inbox card preview | Approving ₹450 adds ₹450 | "December becomes ₹251, ₹251 more" (a refund had been netted while Home showed ₹0) |

### Self-transfer is not visible even when it works

- The Inbox card only says "Moved by UPI" and still offers Bills, Dining and Groceries.
- The compact Inbox list shows it like any other payment.
- Spends shows "Choose a category", with no "Transfer" label and no + or −.
- The Savings account shows "Salary Account ₹20,000" without saying it came in.
- The ₹7,000 pair shows as two separate rows.

**Better:** one row reading "Salary → Savings · Transfer", greyed, with no category prompt.

### Layout and visual

- Month insights has a large blank cream block at the top that looks like a broken or cut-off header.
- "Adds up" ends flush against its last line and looks clipped.
- The Undo message covers the "December becomes" box in Inbox.
- "See the bank's message" looks like a bold heading, not something you can tap.
- Accounts lists bank accounts under the heading "Cards".
- New accounts all get the same blue, so the small colour chips do not tell them apart.
- On the Add account page, a large "Add account" card sits above an "Add account" button.

### Forms and flows

| Screen | What felt strange | Suggestion |
| --- | --- | --- |
| Add account | Last 4 digits opens a letter keyboard | Number pad |
| Add account | Two helper lines under "Bank" say the same thing | Keep one |
| Add account | A bank account offers "Bill day, reward rate, usage mark" | Show for credit cards only |
| Add account | Bank name is free text | Pick from a list, with "Other" |
| Add account | After saving, stays on the "Add account" page | Jump to the new card |
| Add → Moved | Asks "Who did you pay?" and has one account choice | Ask **From** and **To** |
| Home search icon | Opens Spends but no keyboard | Put the cursor in the search box |
| Card → Payments | Says "tap I've paid", but there is no such button when no bill exists | Show the button or change the text |
| Spends search | "1 found, ₹0.00 after credits" for a ₹20,000 transfer | "1 found · transfer, not counted" |
| Spends filters | "Show 9 spends" includes salary and transfers | "Show 9 entries" |
| Spends list | A cash entry with no name is titled "Spend" | "Cash" or the category |
| Accounts | "All cards: 0.0% back" with no reward rate set | Hide until a rate exists |
| Inbox header | View switch looks like a menu; Settings gear is on the right here, left on Home | Clearer icon, same position |

## What works well

- The welcome and permission screens explain plainly what is read and what is not.
- Alerts appeared quickly, and the refund was netted off automatically.
- Adding cash is fast, and the button previews the new month total.
- The "Kind of money" sheet explains each choice and shows its effect before saving.
- Light theme is clean on Home, Inbox and Budgets.

## Status after fixes

Fixed on `fix/ux-review-integration` and re-checked on the same phone with fake data:

- Card strip swipes across its full width and area below; tapping either edge moves a card.
- The Home tab goes Home from Inbox, Spends, search, accounts, Settings and Budgets.
- Transfers to your own account number, and same-name pairs with different references, are proposed. **My own transfer** is one tap, is remembered for that UPI ID, and Undo works.
- Savings shows money moved in; Salary shows the card bill paid.
- The month total is readable in light theme; "No data in November yet" replaces the false comparison; all merchants are listed.
- Move money asks From and To (cards excluded). Last 4 digits opens a number pad. Accounts separates cards from bank accounts.

All items listed as open after the first round are now fixed and checked on the phone: the bank message link, own transfers in "Adds up", the month header, distinct card covers (12 styles), **This is me**, the jump to a newly added card, and saving from Move money.

## Second pass: large data set

6,298 fake rows over two years (8 accounts, about 400 merchants) imported through Settings in about 16 s. Cold start is about 1 s; no crashes or ANRs.

Found and fixed:

- On the first day of a month, Spends showed the first-time-user message although years of spends existed.
- Month filters listed "January", "December" twice with no year.
- The month screen lost its title, total and scope picker while the month was still ₹0.

Still open:

- Fast scrolling in Spends drops frames on the debug build (about half the frames over budget). Not measured on a release build.
- Imported merchants are not listed under Merchants until you approve something (CSV import does not restore them).
- An account that only ever receives transfers is not recreated by CSV import.
- Four instrumented UI tests already fail on `develop` (two look for views that moved, two inflate off the main thread).

## Suggested order of work

1. Home tab always goes Home.
2. Self-transfer: recognise own accounts and UPI IDs, add the one-tap button, remember it.
3. Fix the contradicting numbers (items 1, 2, 4, 5, 8).
4. Fix the invisible amount in light theme.
5. Swipe and tap across the full card strip.
6. Label transfers clearly everywhere.
7. Form and copy polish.

## Not tested or not certain

- **Not tested:** real bank alerts, statements and due dates, Open on laptop, CSV import and export, bill reminders, deleting a saved entry, saving from Add → Moved, large system font, TalkBack.
- **Seen once:** after granting notification access, the welcome screen asked for it again. I granted it from the computer, so it may not happen by hand.
- Your release app may be a different version and can behave differently.
