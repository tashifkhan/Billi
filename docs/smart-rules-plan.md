# Smart rules and merchant icons

Built on 2026-12-25, except where "Not built" says so. The code follows this plan with the changes listed next.

## What changed while building

- There is no `merchant_profiles` table. "Merchant is X, use this icon" is a rule like any other, so one lookup answers it. Pictures are in `merchant_images`, as text, and sync.
- No "Add tags" action. Tags only show up in the CSV export today.
- Rules move up and down from a menu, not by dragging.
- A plan keeps its key. When a rename moves every payment of a merchant, the plan's decision moves with them. A rule links a payment to a plan by giving it the plan's name.
- The old tables stay in the database. `importLegacyRules` copies them on open, after a restore and after a sync.

Not built: showing a price change on a plan, and logos for OpenCode and Midjourney, which simple-icons doesn't have.

## What's wrong today

- Merchant rules only do two things: rename a merchant, or give it a category. They live in two tables, `merchant_renames` and `merchant_mappings`, and match the full name only.
- The rules screen can delete a rule but can't add or edit one. Tapping a rule does nothing.
- One merchant can hide several plans. Google Play charges ₹49 for Snapchat+ under the name "Google Play", so a rename can't tell it from any other Play purchase. The new charge never reaches the confirmed plan.
- Subscription decisions are stored under the merchant's name. Renaming the merchant renames its past transactions, so the plan's key changes and the confirmation is lost.
- Icons come from a fixed list of about 235 brands, matched on whole words. Claude, ChatGPT, OpenCode, iCloud, Cursor and GitHub aren't in it. "ANTHROPICCLAUDESUB" wouldn't match even if they were.
- There's no way to set your own icon.

## 1. Merchant profiles and icons

A new `merchant_profiles` table holds what the user decided about one merchant.

| column | notes |
| --- | --- |
| `key` | primary key, the squashed name `SubscriptionDetector.merchantKey` already produces |
| `displayName` | nullable |
| `iconKind` | `brand`, `category` or `image` |
| `iconRef` | a brand key, a category icon name, or an image id |
| `updatedAt`, `syncId`, `syncStamp` | the same as every synced table |

Images go in their own `merchant_images` table, so loading a list never reads image bytes. Each import is cropped square, scaled to 192 px and saved as WebP or PNG. I'd cap one at 64 KB. At that size they can sit in the database and travel with backup and sync.

One function picks the icon everywhere, in this order:

1. The user's icon for this merchant.
2. A bundled brand logo.
3. For subscriptions, the first letter on the brand colour. Elsewhere, the category icon, as now.

Three places look logos up on their own today: `MerchantBadge`, `CategoryVisuals.kt` and `RankList.kt`. All three move to one `MerchantIcon` composable. That's what makes a chosen icon show on Home, transactions, analytics, subscriptions and the plan page.

Picking an icon: tap the icon on a transaction, a plan or a rule. A sheet offers the bundled logos with search, the category icons, and "Choose an image". Android uses the system photo picker, which needs no permission. The web build uses a file input.

## 2. More bundled logos

`SubscriptionService` already maps run-together statement names to a service. The logo lookup should ask it first, so "ANTHROPICCLAUDESUB" finds Claude's logo.

First batch: Claude, ChatGPT, OpenCode, Cursor, GitHub, iCloud+, Google Play, Google One, Snapchat, YouTube Premium, JioHotstar, Notion, Figma, Canva, Adobe, LinkedIn, Duolingo, Audible, Perplexity.

`BrandLogoData.kt` is generated from PennyWise's list, so ours goes in a second file the generator doesn't touch. Each logo needs its source and licence noted when it's added.

## 3. Smart rules

One `rules` table replaces the two we have. A rule has conditions, actions and an order.

Conditions, all of which must match:

- Merchant is, contains, or starts with
- Amount is, or is between
- Account
- Message contains
- Expense or income

Actions, any number:

- Rename
- Set category
- Set icon
- Add tags
- Link to a subscription
- Leave it out of subscriptions

So "Google Play, exactly ₹49" can become "Snapchat+", with its own icon, linked to its plan. The other Play purchases stay as they are.

How it behaves:

- The first matching rule wins for each action. The user can drag rules into order.
- Rules run in `TransactionWriter` for SMS and notifications, and in statement import. One shared function does the matching.
- Saving a rule shows how many past transactions match and lists them before changing any.
- A field the user edited by hand is never overwritten. That needs a marker per transaction, since `updatedAt` also changes when a rule runs.
- Transactions keep the bank's original name in a new `rawMerchant` column. Rules match on that, so a rename can be undone and a second rule can still match.

On screen: tapping a rule opens it for editing, and there's an Add button. Editing a transaction still offers "Always do this", which opens the rule prefilled.

## 4. Subscriptions on top of rules

- Store a plan's decision under a stable id with a list of matching rules, in place of the merchant name. Renaming then keeps the plan.
- Match new charges to a confirmed plan by rule, then by merchant and amount. This is what fixes Snapchat+.
- Let the user add a plan from any transaction with "This is a subscription".
- Show a price change on the plan when the amount moves by more than 5%.

## Order

1. Profiles, the shared `MerchantIcon`, and the first batch of logos.
2. Image import and the icon sheet.
3. `rawMerchant`, the `rules` table, and a migration that copies both old tables in.
4. The rule editor with its preview.
5. Subscriptions linked by rule.

Each step can ship alone. Step 3 carries the most risk, because it changes how every import is saved and it has to sync with devices still on the old version. The old tables should stay readable for one release.

Tests that matter: the migration keeps every existing rename and category rule, two rules on one merchant split by amount, a hand edit survives a rule run, and an imported icon survives backup and restore.

## Decided

- Imported pictures sync to your other devices.
- A rule never changes past payments on its own. Billi asks each time and shows which payments would change.
