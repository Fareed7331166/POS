# AURA POS: restaurant POS for Android, iOS and web

Kotlin Multiplatform + Compose Multiplatform, one shared codebase, Firebase Firestore as the database.
UI follows the "POS Restaurant (Community)" Figma file. Project layout and versions follow
[ComposeXPOS](https://github.com/ShaoWenbinSaleh/ComposeXPOS) (MIT); the Gradle wrapper is copied from it.

**New here? Read [docs/USER_GUIDE.md](docs/USER_GUIDE.md)** (also built into the app: tap **?** or open **Help**).

## Features
- **Firebase everywhere**: staff log in with Firebase Authentication and their role is read from Firestore (`staff`);
  every product, category, bill (with its products), kitchen ticket, customer and stock change is a Firestore document;
  photos and Excel files are in Firebase Storage and indexed in Firestore (`media`).
- **Admin creates staff logins** in the app (Staff > Add staff) without being signed out.
- **Bills list** with a **Products sold** view; each saved bill keeps a snapshot of its products.
- **In-app help** for every screen, filtered by role.
- **Staff roles** (enforced in the app and in Firestore/Storage rules):

  | Role | Can do |
  |---|---|
  | Admin | Everything: add, edit and delete products and categories, inventory, kitchen stations, settings, staff, voids, cloud backups |
  | Cashier | Take orders and payments, settle open bills, orders history, customers, kitchen view, end of day, exports |
  | Order taker | Take orders and send them to the kitchen (no payment), add items to open bills, see what's ready |
  | Kitchen | Kitchen screen only, in full-screen kitchen mode |

  The first account (Set up AURA POS) becomes Admin; the admin then creates every other login on the **Staff** screen.
- **Pay later**: "Send to kitchen" creates an unpaid order; **Open bills** shows every unpaid table with kitchen progress, *Add items* (sent to the kitchen as an add-on ticket), *Print bill* and *Take payment*.
- **Firebase Storage**: product photos uploaded from the phone or computer (resized on Android/iOS), and a cloud copy of every Excel export plus one-tap **Back up everything now** (Settings), downloadable from any device.
- **New order**: category rail, sub-category filters, search, product grid, sizes, dine-in / takeaway / delivery, table number, customer, discount, tax, cash / card / wallet payment with change, on-screen receipt, print bill and receipt.
- **Orders**: Today / 7 days / 30 days / All, search, load more, reprint, void (restores stock).
- **Customers**: add, edit, delete, search, order count and total spent updated automatically.
- **Inventory**: ingredients in g / ml / pcs, recipes per product, automatic deduction on every sale, purchases, wastage, stock counts, full stock history, low-stock alerts, out-of-stock products disabled in the POS.
- **Menu**: categories (icon + filters), products, sizes, recipes, on-sale switch, one-tap sample menu.
- **Home**: today's sales, orders, average order, items sold, 7-day chart, payment split, top items, low stock.
- **Kitchen** (live, via Firestore):
  - Each paid order becomes one ticket per **station** (e.g. Bar, Kitchen, Bakery), routed by menu category.
  - Ticket cards show order number, table, items, kitchen notes and a timer that turns amber after 10 minutes and red after 20.
  - Tap items to tick them off; New → In progress → Ready → Served, with Recall.
  - **Pickup board** tab (Preparing / Ready numbers) for a customer-facing screen.
  - **Kitchen mode** hides navigation for a dedicated kitchen tablet.
  - Kitchen order tickets (KOT) print manually or automatically per station, optionally to a station's own printer.
  - Excel export of today's tickets with preparation times and average prep time per station.
  - Voiding an order cancels its tickets.
- **Kitchen notes** per item at the till (with quick notes like "No onion").
- **Cashier**: end-of-day Z report for any day, print and export.
- **Settings**: store details, currency, tax rate, printer IP / port / paper width, test print.
- **Excel export** (.xlsx) from Orders, Customers, Inventory, Menu and Cashier. Written in pure Kotlin
  (`export/XlsxWriter.kt`), so it works identically on every platform: share sheet on Android/iOS, download on web.
- **Login** with Firebase Auth (email + password).

## Project structure
```
composeApp/src/
├── commonMain/   all UI, ViewModels, models, Firestore repositories, Excel + receipt code
│   ├── data/        Repositories.kt (Firestore), SampleData.kt
│   ├── export/      ZipWriter, XlsxWriter, ExcelExports
│   ├── print/       ReceiptBuilder, ESC/POS encoder
│   ├── platform/    FileSaver + ReceiptPrinter interfaces
│   └── ui/          neworder, orders, kitchen, customers, inventory, menu, home, cashier, settings, auth
├── androidMain/  MainActivity, share-sheet export, LAN printer over TCP
├── iosMain/      MainViewController, share-sheet export, LAN printer via Ktor sockets
└── jsMain/       browser entry, Firebase web config, download export, browser print
iosApp/iosApp/    SwiftUI host (iOSApp.swift, ContentView.swift)
```

## Setup
1. **Firebase**: follow [docs/FIRESTORE.md](docs/FIRESTORE.md). In short: create a project, enable
   **Firestore**, **Storage** and **Authentication > Email/Password**, put your project id in `.firebaserc`,
   then run `firebase deploy --only firestore,storage` to publish the rules.
   Storage needs the **Blaze (pay-as-you-go)** plan for new projects; it still has a free monthly allowance.
2. **Android**: add an Android app with package `com.aurapos` (new package name after the rename), download `google-services.json` into `composeApp/`.
   Run `./gradlew :composeApp:installDebug` or use Android Studio.
3. **Web**: add a Web app in Firebase, paste its config into `composeApp/src/jsMain/kotlin/com/aurapos/main.kt`.
   Run `./gradlew :composeApp:jsBrowserDevelopmentRun`. Build for hosting with `./gradlew :composeApp:jsBrowserDistribution`.
4. **iOS**:
   - Create the Xcode project with the JetBrains KMP wizard (kmp.jetbrains.com, Android + iOS) and replace its
     `iosApp/iosApp/*.swift` with the files in this repo, or open the wizard's `iosApp` and point it at this module.
     The framework is named `ComposeApp`.
   - Add an iOS app in Firebase, put `GoogleService-Info.plist` in the iosApp target.
   - In Xcode add the Swift package `https://github.com/firebase/firebase-ios-sdk` with **FirebaseCore**,
     **FirebaseAuth** and **FirebaseFirestore** (the GitLive SDK links against these).
5. Create the first account (it becomes Admin), open **Menu > Load sample menu** (also creates Bar, Kitchen and
   Bakery stations), take an order, and watch it appear on the **Kitchen** tab. For a kitchen tablet,
   sign in on it, open Kitchen, pick its station and tap the full-screen icon.

## How the data works
| Collection | Contents |
|---|---|
| `categories`, `products` | Menu. Products hold sizes and a recipe (`inventoryItemId` + quantity per serving). |
| `orders` | Every order with its items, totals, payment, status (`PAID` / `VOIDED`). |
| `customers` | Profile plus `ordersCount` and `totalSpent`, incremented with each order. |
| `inventory` | Stock in base units (g, ml, pcs) as whole numbers, reorder level, cost. |
| `stockMovements` | Log of every stock change: sale, purchase, wastage, count, void restore. |
| `kitchenTickets` | One ticket per order per station, with item checklist and timestamps. |
| `stations` | Kitchen stations and the categories each prepares. |
| `staff`, `meta/owner` | Staff profiles with roles; `meta/owner` marks the first admin. |
| Storage `products/`, `exports/` | Product photos; Excel exports and backups by date. |
| `settings/store` | One shared settings document. |

- Money is stored as whole paisa (`Long`), never `Double`.
- Placing an order is **one atomic batch**: order + kitchen tickets + ingredient deduction (`FieldValue.increment`) + stock log + customer totals.
- Full schema, example documents, order flow, indexes and cost notes: [docs/FIRESTORE.md](docs/FIRESTORE.md).
- **Offline**: Firestore caches on Android and iOS. Writes are started without waiting for the server
  (`Writes` in `Repositories.kt`), so the till keeps working without internet and syncs when it returns.
  Sync errors (such as a permissions problem) appear as a snackbar.

## Notes and limits
- **Not compiled in this environment.** Versions in `gradle/libs.versions.toml` match ComposeXPOS
  (Kotlin 2.2.21, Compose Multiplatform 1.10.0). Check the latest **GitLive Firebase** release
  (`dev.gitlive:firebase-*`) for compatibility with your Kotlin version and adjust if Gradle complains.
- **Web uses the Kotlin/JS target, not Wasm**: GitLive Firebase supports JS but not Wasm (ComposeXPOS ships both
  because it has no Firebase).
- **Fonts on web**: Compose on the web only renders glyphs in its bundled fonts. For Urdu or emoji in product
  names, bundle a font with Compose Resources (ComposeXPOS bundles Noto fonts for this).
- **Printing**: ESC/POS is sent as ASCII; for Urdu receipts print as an image instead.
- **Kitchen screens need internet** to receive tickets (Firestore syncs through the cloud, not the LAN).
  Turn on auto-print for a station if you want paper tickets as a backup.
- **Next steps**: staff roles in rules, new-ticket sound alert, table floor plan, modifiers beyond sizes,
  FBR/PRA invoice integration, Cloud Functions for daily aggregates when order volume grows.
