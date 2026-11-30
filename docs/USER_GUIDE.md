# AURA POS user guide

The same guides are inside the app: tap **?** in the top bar for the screen you're on, or open **Help**
for every topic your role can use.

## Where everything is saved
| What | Where in Firebase |
|---|---|
| Staff logins (email + password) | Firebase Authentication |
| Staff name and role | Firestore `staff/{uid}` |
| Categories, products, sizes, recipes | Firestore `categories`, `products` |
| Product photos and Excel files | Firebase Storage `products/`, `exports/` |
| List of every uploaded file | Firestore `media` |
| Every bill with its products | Firestore `orders` (items include name, size, qty, price, note, category, photo) |
| Kitchen tickets | Firestore `kitchenTickets` |
| Customers, stock, stock history | Firestore `customers`, `inventory`, `stockMovements` |
| Store settings | Firestore `settings/store` |

## Roles
| Role | Screens | Can |
|---|---|---|
| Admin | All | Everything: products, inventory, stations, settings, staff, voids, backups |
| Cashier | New Order, Open bills, Orders, Kitchen, Customers, Cashier, Help | Take orders and payments, close the day |
| Order taker | New Order, Open bills, Kitchen, Help | Take orders and send them to the kitchen, add items to bills |
| Kitchen | Kitchen, Help | Work tickets, pickup board |

## 1. First-time setup (admin)
1. Sign-in screen > **First time? Set up AURA POS** > enter your name, email, password > **Create admin account**.
2. **Settings**: store name, address, phone, currency, tax rate > **Save changes**.
3. **Settings**: printer IP, paper width > **Print test page**.
4. **Menu** > **Load sample menu** to explore, or add your own (section 4).
5. **Inventory**: add ingredients with opening stock and reorder level.
6. **Menu**: open each product > **Recipe** > add ingredients and amounts.
7. **Kitchen** > gear icon > **Add station** (e.g. Bar: Coffee, Beverages; Kitchen: Food).
8. **Staff** > **Add staff**: name, email, temporary password, role > **Create login**. Share the email and password.

## 2. Test-run checklist (run the full flow once)
| # | Who / device | Do | You should see |
|---|---|---|---|
| 1 | Admin, phone | Sign in | New Order screen with the menu |
| 2 | Kitchen account, tablet | Sign in | Kitchen screen, full screen |
| 3 | Order taker | New Order > Dine-in > table 4 > 2 Cortado (note "less sugar") + 1 Pizza > **Send to kitchen** | "Sent to kitchen: order #…" |
| 4 | Kitchen tablet | — | Two tickets: Bar (Cortado, note in orange) and Kitchen (Pizza) |
| 5 | Kitchen | Tick items > **Ready** | Ticket moves to Ready; Open bills shows "Food ready" |
| 6 | Order taker | Open bills > table 4 > **Add items** > 1 Cake > **Add to order** | Kitchen gets a new ticket marked Add-on |
| 7 | Cashier | Open bills > table 4 > **Print bill**, then **Take payment** > Cash > Confirm | Receipt; bill leaves Open bills |
| 8 | Admin | Orders > **Bills** and **Products sold** | The bill with all 3 products; totals per product |
| 9 | Admin | Inventory > Stock history | Beans, milk, flour… deducted with the order number |
| 10 | Cashier | Cashier > **Print Z report** > **Export to Excel** | Report, and the file in Settings > Cloud backups |
| 11 | Firebase console | Firestore > `orders` | The order document with its `items` list |

## 3. A normal day
1. Everyone signs in; the kitchen tablet opens **Kitchen**.
2. Admin checks **Home** for low stock.
3. Dine-in: **New Order** > table > items > notes > **Send to kitchen**.
4. Kitchen: tick items > **Ready** > **Served**.
5. Extra items: **Open bills** > **Add items** > **Add to order**.
6. Payment: **Open bills** > **Print bill** > **Take payment** > method > **Confirm payment** > **Print**.
7. Takeaway: **New Order** > items > **Payments** (cashier).
8. Close: **Cashier** > match cash > **Print Z report** > **Export to Excel**.

## 4. Products (admin): add, edit, delete
- **Add**: Menu > **Add product** > name, category, filter, price, sizes (`Regular=0, Large=150`), **Upload photo**, recipe > **Save product**.
- **Edit**: tap the product, change anything > **Save product**.
- **Delete**: open the product > **Delete** (its photo is removed from Storage too).
- **Hide for today**: switch **On sale** off.
- Categories: **Categories > Add** or **Edit** (only empty categories can be deleted).

## 5. Kitchen
- Colours: green under 10 min, amber 10–20, red over 20.
- Tap items to tick; **Ready** when done; **Served** when delivered; **Recall** to send back.
- Station chips: show only one station (e.g. Bar tablet).
- **Pickup board**: customer screen with Preparing and Ready numbers.
- Paper tickets: gear icon > station > **Print tickets automatically**.

## 6. Bills list (Orders)
- **Bills**: every order with time, table, products, payment, total, status.
- **Products sold**: quantity and revenue per product for the period.
- Tap a bill to reprint; admins can **Void** (stock goes back).
- **Export to Excel**: Orders sheet + Order items sheet (one row per product per bill).

## 7. Staff
- **Add staff** creates the Firebase login and saves the role in Firestore; you stay signed in.
- Tap a person: change role, rename, **Send password reset email**, or switch off **Can sign in**.
- Forgot password: on the sign-in screen type the email > **Forgot password?**

## 8. Backups
- Every Excel export is copied to Firebase Storage.
- **Settings > Back up everything now** saves one workbook with orders, customers, products and stock.
- Download any cloud file on any device from **Settings > Cloud backups**.

## Troubleshooting
| Problem | Fix |
|---|---|
| "Waiting for approval" after sign-in | Admin: Staff > tap the person > choose a role > Save |
| "Couldn't save to the cloud" message | Check internet; check the person's role allows the action |
| Order not on the kitchen screen | Both devices need internet; check the station's categories |
| Product greyed out | An ingredient is out of stock: Inventory > Update stock |
| Photo upload fails | Enable Storage, deploy `storage.rules`, keep photos under 3 MB |
| Printer does nothing | Same Wi-Fi as the printer, correct IP, port 9100, Print test page |
