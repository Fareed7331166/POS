# Firestore setup and data model

## 1. Create and connect the project
1. Firebase console > **Add project**.
2. **Build > Firestore Database > Create database**. Pick the region closest to your restaurants
   (for Pakistan, a Middle East or Asia region such as `asia-south1` keeps latency low). Start in production mode.
3. **Build > Authentication > Sign-in method > Email/Password > Enable**.
4. Register the apps (Project settings > Your apps):
   - Android, package `com.easypos` > download `google-services.json` into `composeApp/`.
   - iOS > download `GoogleService-Info.plist` into the Xcode iosApp target.
   - Web > copy the config into `composeApp/src/jsMain/kotlin/com/easypos/main.kt`.
5. Deploy the rules and indexes with the Firebase CLI:
   ```bash
   npm install -g firebase-tools
   firebase login
   # put your project id in .firebaserc
   firebase deploy --only firestore
   ```
6. Optional, host the web POS on Firebase Hosting:
   ```bash
   ./gradlew :composeApp:jsBrowserDistribution
   firebase deploy --only hosting
   ```
   Then add the hosting domain under Authentication > Settings > Authorized domains.

## 2. Collections
All money is whole paisa (`int`). All times are epoch milliseconds (`int`). Enums are stored as strings.

| Collection | Doc id | Written by | Read by |
|---|---|---|---|
| `categories` | random / `cat-*` | Menu | POS, Menu, Stations |
| `products` | random / `p-*` | Menu | POS, Menu |
| `orders` | random | POS (create), Orders (void) | Orders, Home, Cashier |
| `kitchenTickets` | `{orderId}_{stationId}` | POS (create), Kitchen (progress), Orders (void) | Kitchen |
| `stations` | random / `kitchen` | Kitchen > Stations | POS (routing), Kitchen |
| `customers` | random | Customers, POS (totals) | Customers, POS |
| `inventory` | random / `inv-*` | Inventory, POS (deduction) | Inventory, POS, Home |
| `stockMovements` | random | Inventory, POS, Orders (void) | Inventory |
| `settings` | `store` | Settings | everyone |

### Example documents
`orders/{id}`
```json
{
  "id": "8c1e...", "orderNo": "261201-4F2A", "type": "DINE_IN", "tableNo": "4",
  "customerId": null, "customerName": "Walk-in customer",
  "items": [{ "productId": "p-cortado", "name": "Cortado", "categoryId": "cat-coffee",
              "size": "Large", "unitPrice": 70000, "quantity": 2, "note": "less sugar" }],
  "subtotal": 140000, "discount": 0, "taxPercent": 0.0, "tax": 0, "total": 140000,
  "paymentMethod": "CASH", "amountPaid": 150000, "status": "PAID",
  "createdAt": 1764583200000, "createdBy": "cashier@shop.pk",
  "kitchenTicketIds": ["8c1e..._st-bar"]
}
```

`kitchenTickets/{orderId}_{stationId}`
```json
{
  "id": "8c1e..._st-bar", "orderId": "8c1e...", "orderNo": "261201-4F2A",
  "stationId": "st-bar", "stationName": "Bar", "type": "DINE_IN", "tableNo": "4",
  "items": [{ "name": "Cortado", "size": "Large", "quantity": 2, "note": "less sugar", "done": false }],
  "status": "NEW", "createdAt": 1764583200000,
  "startedAt": null, "readyAt": null, "servedAt": null
}
```

`stations/{id}`
```json
{ "id": "st-bar", "name": "Bar", "categoryIds": ["cat-coffee", "cat-bev"],
  "printerIp": "192.168.1.60", "autoPrint": true, "sortOrder": 1 }
```

## 3. How an order flows
```
Cashier taps "Confirm payment"
  └─ one atomic batch (works offline, syncs later)
       ├─ orders/{id}                       new order
       ├─ kitchenTickets/{id}_{station}     one per station (Bar, Kitchen, Bakery...)
       ├─ inventory/{item}.quantity         -= recipe x qty   (FieldValue.increment)
       ├─ stockMovements/{id}               one per ingredient
       └─ customers/{id}                    ordersCount +1, totalSpent += total
Kitchen screens (listening live)
  NEW ──Start / tick an item──► PREPARING ──Ready──► READY ──Served──► SERVED
                                    ▲                  │
                                    └──── Recall ──────┘
Void from Orders: order → VOIDED, its tickets → CANCELLED, ingredients restored.
```
Items whose category isn't assigned to a station go to the default **Kitchen** station, so nothing is lost.

## 4. Queries and indexes
Every query uses a range and an `orderBy` on the **same** field (`createdAt`, `name` or `sortOrder`),
so Firestore's automatic single-field indexes are enough and `firestore.indexes.json` is empty.
The kitchen screen loads tickets from yesterday and today and filters status on the device.
If you add a query like `where status == X orderBy createdAt`, Firestore will log a link that
creates the needed composite index; add it to `firestore.indexes.json` too.

## 5. Offline behaviour
- Android and iOS keep a local cache; the POS keeps taking orders without internet and syncs later.
- Writes are started without waiting for the server (`Writes` in `data/Repositories.kt`).
  A rejected write (for example, blocked by rules) shows as a message at the bottom of the screen.
- Kitchen screens only see a new ticket once the cashier's device is back online, so give the
  kitchen and cashier devices reliable Wi-Fi, or enable auto-print so paper tickets still come out.

## 6. Cost notes
- Each order is about 3 + (ingredients) + (stations) writes. A busy café doing 500 orders a day stays far
  below the Spark (free) plan's daily write quota only if recipes are short; check the current quotas
  on the Firebase pricing page and move to Blaze when needed.
- Listeners re-read only changed documents, so leaving the Kitchen screen open all day is cheap.
- For large histories, add Cloud Functions that roll up daily totals instead of reading every order.
