# E-commerce Microservices Platform

An online clothing store built as Spring Boot microservices with a React front end and a full admin panel.
The store starts empty: admins create departments, categories, brands and products (with uploaded photos),
set prices, sizes, colours and stock, and arrange the home page. Customers browse, filter (by size and
colour too) and search the catalog, keep a bag, save products for later, sign in with a password or with
Google (and reset a forgotten password by email), keep their name, password and delivery addresses up to date,
and pay by card through Stripe or in cash on delivery, with discount codes. They get recommendations from real orders and from what they viewed, an email when an order
is confirmed, shipped or cancelled, can cancel an order until it is being prepared, and can rate and review
what was delivered to them. Admins ship, refund and cancel orders, record cash payments, create discount
codes, moderate reviews, manage user accounts, see every email sent and follow sales on a dashboard.
It is also a marketplace: anyone with an account can apply to open a shop, and once an admin approves it they
sell their own products beside the store's, with their shop's name on them and a shop page.

Nothing is faked: there is no sample catalog, and every price is read from the catalog on the server
when an order is placed.

## Stack

- **Backend:** Java 25, Spring Boot 4.2, Spring Security 7, Spring Data JPA, MySQL 8.4, Redis 8 (catalog cache),
  Stripe Java SDK, JJWT
- **Frontend:** React 19, Vite 8, MUI 9 with MUI X Charts, Redux Toolkit (RTK Query), React Router 8,
  React Hook Form, Stripe Elements
- **Runtime:** Docker Compose, with nginx serving the app and routing `/api/*` to the services

## Architecture

| Service | Port (internal) | Own data | What it does |
|---|---|---|---|
| `web` (React + nginx) | 80, published as `WEB_PORT` (3000) | – | Storefront and admin panel; proxies `/api/<service>/` to the services below |
| `authentication-service` | 7000 | MySQL `auth_db` | Sign-up, password sign-in (BCrypt), Google sign-in, password reset links, profiles and saved addresses, JWTs, admin user management |
| `common-data-service` (catalog) | 9000 | MySQL `catalog_db`, Redis, disk volume | Catalog, filters, home page, banners, image uploads, stock reservations, similar-product suggestions |
| `payment-service` (orders) | 9050 | MySQL `order_db` | Checkout with Stripe or cash on delivery, orders, fulfilment, refunds, cancellations, sales stats |
| `review-service` | 9120 | MySQL `review_db` | Ratings and reviews by customers who received the product, moderation |
| `wishlist-service` | 9110 | MySQL `wishlist_db` | Saved items of signed-in customers |
| `discount-service` | 9130 | MySQL `discount_db` | Discount codes, their rules and uses |
| `recommendation-service` | 9140 | MySQL `recommendation_db` | "Customers also bought", learned from placed orders |
| `notification-service` | 9150 | MySQL `notification_db` | Emails to customers (orders, returns, password reset links), sellers and staff, with retries and an admin log |
| `search-suggestion-service` | 10000 | in memory | Type-ahead suggestions, rebuilt from the catalog every 10 seconds |
| `seller-account-service` | 7500 | MySQL `seller_db`, private disk volume | Marketplace shops: applications, approval and suspension, shop pages, holidays, identity verification documents |
| `finance-service` | 9160 | MySQL `finance_db` | Marketplace money: commission rates, each shop's balance (a ledger), bank details, payouts and statements |

**Each service owns its data.** Every service has its own database and its own MySQL user, which can reach
that database only (one MySQL server runs them all; `db-init` creates the databases and users on start).
No service reads another's tables: they work together through APIs only.

How they work together:

- **Orders → catalog**: prices and stock come from the catalog; stock is reserved per order.
- **Orders → discounts**: the code is priced by discount-service and one use is held for the order.
- **Reviews → orders**: may this customer review the product (was an order with it delivered)?
- **Reviews → catalog**: each product's rating, for stars on cards and the **Top rated** sort.
- **Wishlist, discounts, reviews → catalog**: product names, prices and whether a product is still for sale.
- **Catalog → reviews, wishlist**: a deleted product's reviews and saved entries are dropped.
- **Orders → recommendations, discounts, notifications**: what happened to each order (placed, paid, shipped,
  cancelled). Every change to an order is marked in the same database transaction, and a job sends what
  changed every few seconds, retrying until the other service answers (a transactional outbox). Only order
  references and product ids go to recommendations and discounts; notifications gets what the email shows.
- **Auth → notifications**: password reset emails.
- **Sellers → catalog, notifications**: each shop's name and status (the catalog shows or hides the shop's
  products to match), and the emails about applications and decisions, sent and retried until they arrive.
- **Orders → sellers**: which shop a signed-in seller owns, and each shop's status and contact email, for a
  seller's own orders and the emails about them.
- **Orders → finance**: what each shop earned from each of its packages: the items and their categories, the
  delivery charge, the cash its courier collected, refunded returns and whether a return is still open. Sent
  through the same outbox, again whenever the figures change; finance-service posts only the difference.
- **Finance → sellers, notifications**: who runs a shop and where to email it; emails about payouts.

A service that is down never loses an update: ratings, product deletions and order events are kept and sent
again until they arrive. Admin is a role, not a service: each service checks the `ADMIN` role in the token
for its own `/admin/` endpoints.

Only the `web` container is published. The browser talks to one origin, and nginx forwards
`/api/<service>/` to the matching service. The services share one JWT signing secret: the authentication
service issues tokens, and the other services verify them. Service-to-service calls use `INTERNAL_API_KEY`,
and nginx blocks `/internal/` paths from outside.

### Checkout and stock

1. The browser sends the bag (product ids, the chosen colour/size and quantities), the delivery address and the
   delivery option. It never sends a price.
2. The payment service reads prices and stock from the catalog, stores a pending order and creates a Stripe
   PaymentIntent for the server-computed total.
3. Stripe Elements confirms the card with Stripe; card numbers never reach these servers.
4. The payment service checks the PaymentIntent with Stripe, marks the order paid and reserves the stock in
   the catalog (idempotent, retried every minute if the catalog is down). If an item sold out in the meantime,
   the order is cancelled and refunded automatically.
5. Stripe webhooks keep orders in step with Stripe, including refunds made in the Stripe dashboard.

### Cash on delivery

Turned on with `COD_ENABLED` (default on) and works without Stripe. Customers must be signed in, because a
cash order takes stock before anyone has paid; `COD_MAX_OPEN_ORDERS` limits how many unpaid cash orders one
account can have on the way, `COD_MAX_ORDER_TOTAL` caps the order total and `COD_FEE` adds a handling fee.

1. The order is priced from the catalog like a card order (the browser also sends the total it showed, and
   the order is refused if prices changed), saved as **Cash due** and its stock is taken straight away.
2. The admin ships it as usual. If the customer refuses the parcel, **Cancel order** works even after
   shipping and puts the items back into stock.
3. When the courier hands over the money, **Record cash received** marks the order paid and delivered. Sales
   figures count cash orders from that day; the dashboard shows the cash still to collect.
4. Refunds for cash orders are paid back outside the store (cash or bank transfer) and recorded in the admin
   panel so the sales figures stay right.

### Recommendations

- **Customers also bought** (product page, and first in the other shelves): products that appear in the same
  placed orders, most shared orders first (recommendation-service). Abandoned checkouts, cancelled orders
  and full refunds are left out, and only product ids leave the order service.
- **You may also like / Recommended for you / You might also like** (product page, home page, bag): products
  for sale that share a category (3 points), brand (2) or, alongside one of those, department (1) with what
  the shopper viewed, ordered or has in the bag. The most recently viewed product counts most. Out-of-stock
  and hidden products are never suggested.
- **Recently viewed**: kept in the browser only (last 20 products), with a button to clear it.

### Sizes and colours

- In the admin product form, **Sizes and colours** holds one row per colour and/or size, each with its own
  stock (**Add sizes XS–XL** fills in the usual sizes). The product's stock is then the total of the rows.
  Spelling is tidied on save (`m` → `M`, `navy BLUE` → `Navy blue`), the same colour and size cannot be listed
  twice, and if one row has a colour every row needs one (the same for sizes). Products without rows are sold
  as one item, as before.
- Shoppers choose a colour and size on the product page; sizes sold out in the chosen colour stay visible but
  cannot be picked. Each size is its own line in the bag, and orders keep the colour and size, so the admin
  sees what to pack.
- Stock is taken from the chosen size and from the product's total in one step (all or nothing, idempotent
  per order). If an admin removes a size while an order holds it, cancelling that order takes back the sale
  without inventing stock.
- The product list has **Size** and **Colour** filters. They count only what is in stock, and together they
  mean "black in M", not "black, or anything in M".

### Emails and forgotten passwords

- Customers get an email when their order is confirmed (cash on delivery orders when placed, card orders once
  paid), when it ships (with the carrier and tracking number, if the admin entered them), when it arrives, when it is cancelled
  (with the refund, if any), and when a return is approved, rejected or refunded. Orders placed before this
  version are not emailed.
- **Forgot password?** on the sign-in page emails a link to choose a new password. A link works once, for 30
  minutes, and asking again within a minute sends nothing new. The page answers the same whether or not the
  email has an account, so it cannot be used to find out who shops here, and nginx limits how often an address
  can ask. Saving the new password signs the customer in and makes older links useless.
- Emails are kept in notification-service's database and sent by a job every few seconds. If the mail server
  cannot be reached, they are retried for about four hours (a reset link only until it expires). Order emails
  come through the order service's outbox, so a restart never loses one or queues it twice.
- **Admin → Emails** lists every email with its status, shows what was sent, and can send a failed order email
  again. The text of a reset email is deleted once it has been sent, so the link cannot be read from the log.
- With the default settings, emails go to **Mailpit**, a test mailbox at http://localhost:8025 (open on the
  server only) that keeps them and delivers nothing. Fill in the `SMTP_*` settings to email customers.

### Your account

- **Your account** (account menu → My account) lets customers change their name, change their password (the
  current one is needed, and nginx limits tries per address) and keep up to 10 delivery addresses. Email and
  username stay as they are.
- Customers who signed up with Google have no password; the page offers to email them a link to choose one,
  after which they can sign in either way.
- At checkout, signed-in customers start from their default address and can switch to another saved one; the
  form stays editable. A new address can be saved for next time with one tick (ticked for the first one).
- Changing the name issues a new sign-in token, since reviews show the name from it ("First L.").

### Returns

- On a delivered order, **My orders** shows a **Returns** section: the customer picks the items and how many,
  gives a reason and an optional note, and can see each request's state or withdraw it until it is refunded.
  Returns are open for `RETURN_WINDOW_DAYS` (default 30) after delivery, one request at a time per order, and
  only for what has not already been returned. A cash order opens for returns once the cash is recorded.
- **Admin → Returns** lists requests (new, approved and waiting for the items, refunding) and opens each one.
  The admin approves it with instructions for sending the items back, or rejects it with a reason; both are
  emailed to the customer. Once the items arrive, the admin refunds them: the suggested amount is the items'
  share of what was paid after any discount, without delivery, and can be changed (0 if nothing is due).
  Card orders are refunded through Stripe; for cash orders the refund is recorded and the store pays it back
  by hand. The customer is emailed when it is done.
- Refunding can put the items back in stock. The catalog only accepts as many as the order took and not
  already given back, once per return, so retries and later cancellations never count an item twice. If the
  catalog cannot be reached, the stock is retried every minute. A refund that stops half way (for example
  Stripe failing) leaves the return open, and finishing it never sends money twice.
- The admin order page lists the order's returns.

### Tracking, back in stock and size guides

- **Track an order** (footer link, and the button on a guest's order confirmation) shows where an order is
  from its number and the email it was placed with: the steps so far, the carrier and tracking number, the
  items, the total and the delivery town, never the street, phone or card. A wrong email gets the same answer
  as an unknown number, and nginx limits how often an address can ask. Guests' order emails link to it. For
  an order placed with an account, it also offers to sign in to see all of it.
- **Email me when it's back**: on a sold-out product, or a sold-out colour or size of one that is otherwise in
  stock, shoppers leave their email (filled in when signed in). The catalog checks every minute and sends one
  email per sign-up when that product or size has stock again; signing up again later asks for one more. An
  address can wait for up to 20 things at once, and nginx limits sign-ups per address. Sign-ups for deleted
  products or sizes are dropped, and old ones are deleted after six months (sent ones after a month). The admin
  product page shows how many shoppers are waiting.
- **Size guides**: in **Admin → Catalog setup → Categories**, the ruler button gives a category a size chart:
  one row per line, headings first, values separated by commas or pasted from a spreadsheet, with a live
  preview (up to 30 sizes and 8 columns). Products in that category show a **Size guide** link next to their
  sizes.

### Store operations

- **Delivered email**: when an order is marked delivered (or its cash is recorded), the customer is told it has
  arrived. For orders with an account it gives the last day to ask for a return (dates in `STORE_TIME_ZONE`) and
  points to reviews. Orders placed before this version don't get it, so a later refund never announces an old
  delivery.
- **Low-stock emails**: every 15 minutes the catalog looks for products, and sizes or colours of products, on
  sale with `LOW_STOCK_THRESHOLD` (default 5) or fewer left, and sends one email listing what newly dropped to
  `LOW_STOCK_EMAILS` (the admins in `ADMIN_EMAILS` unless set). An item is mentioned again only after it has been
  restocked above the threshold and drops again. The dashboard's **Running low** list uses the same threshold and
  shows sizes, not just product totals.
- **Export**: **Admin → Orders → Export** downloads a CSV file (opens in Excel, Numbers or Google Sheets) of the
  orders placed between two days, with the page's filters: one row per order (totals, refunds, delivery address,
  tracking, dates) or one row per item sold (for sales by product). Times are in the admin's time zone, amounts
  are plain numbers, and text that a spreadsheet could run as a formula is made safe. The file holds customers'
  addresses and phone numbers, so keep it private.

### Marketplace sellers

- **Opening a shop**: anyone with an account can apply from **Sell on <store>** (in the footer and the account
  menu) with a shop name, a description and an email for the store to reach them. One shop per account, and
  shop names are unique. The admins in `ADMIN_EMAILS` are emailed and decide in **Admin → Sellers**: approve, or
  reject with a reason, which the seller is emailed; they can change the application and send it again.
- **The seller panel**: an approved seller signs in with their own account and gets their own back office at
  `/seller` (**Seller panel** in the account menu), laid out like the admin panel: a dashboard (products for
  sale, hidden and sold out, units sold, what is running low), their products, added and edited with the admins'
  product form (photos, sizes and colours, stock) under the store's departments, categories and brands, and shop
  settings (name, description, contact email, the shop page's address). A seller sees and changes only their own
  shop and products.
- **Shoppers** find sellers' products beside the store's, with **Sold by** linking to the shop's page
  (`/shops/<shop>`). Admins can filter **Admin → Products** by shop and still edit any product.
- **Suspending**: suspending a shop (with a reason, emailed to the seller) hides its products at once and stops
  the seller changing them; reinstating it puts back exactly what was on sale. seller-account-service owns the
  shops; the catalog keeps a copy of each shop's name and status, sent within seconds and retried until it
  arrives.
- **One order, a package per seller**: the shopper has one bag, one checkout and one payment. The order is
  split into packages, one for the store's own products and one per shop, each with its own number
  (`16-2` is package 2 of order 16), status and tracking. A discount is shared between packages by their value;
  on a cash order each package's courier collects that package's share of the total.
- **Sellers' orders**: the seller panel's **Orders** lists only the seller's own packages, the waiting ones first
  and oldest first, with the count beside **Orders** in the menu. A seller accepts or rejects a new order (with a
  reason the customer sees), marks it packed, prints a 4×6 shipping label (address, a scannable Code 128 barcode,
  the cash to collect and a packing list), ships it with the courier and tracking number, and marks it delivered.
  **Customers** lists who bought from the shop. Sellers are emailed each new order and each cancellation; once a
  package is rejected or cancelled, its customer's street address, phone and email are hidden from the seller.
- **Rejecting a package** puts its items back in stock and, on a card order, refunds its share at once; on a
  cash order it comes off what the customer pays. The rest of the order goes ahead; rejecting the last package
  cancels the order. Customers are emailed when each shop's package is sent or can't be sent, and the order
  page and tracking show each package with who sends it.
- **Admins** see every package of an order in **Admin → Orders**, can move any of them along or reject one, and
  filter the list by shop (**Sold by**). A cash order is paid when the admins record the cash, as before.
- **Low-stock emails** cover the store's own products only.
- **Upgrading orders**: on its first start, payment-service gives each existing order one package (the store's),
  at its current step, so older orders keep working.

### Shop pages, holidays and verification

- **Shop page**: in **Shop settings** a seller adds a logo, a banner and their shipping and return policies, shown on
  their shop page.
- **Holiday mode**: a seller going away picks the day they are back (optional) and a message for shoppers. Their
  products are hidden from the store until then and the shop page says why; the shop opens again by itself on that
  day (in `STORE_TIME_ZONE`), or when the seller says they are back. Orders already placed still need sending, and
  the seller can keep changing their products: what they leave "For sale" goes back on sale with them.
- **Verification**: a seller sends identity documents (an ID card or passport, and optionally a business
  registration or proof of address: PDF, JPEG or PNG up to 10 MB, recognised by their content) and sends them for
  checking. The files are kept in seller-account-service's own private volume (`seller-documents`), never served by
  the web server: only the shop's owner and the store's admins can open them, as downloads. The admins are emailed,
  open the documents in **Admin → Sellers**, and verify the shop or send the documents back with a reason (the seller
  is emailed either way). Verified shops get a **Verified seller** badge on their shop page and beside "Sold by", and
  only verified shops can be paid out.

### Marketplace money

- **Commission**: the store keeps a share of each item's price when a shop's package is delivered. Admins set a
  standard rate (`COMMISSION_PERCENT` on the first start, then **Admin → Finance → Commission rates**), rates for
  some categories and rates agreed with some shops: the shop's own rate wins, then the product's category, then
  the standard rate. A change applies to orders placed from then on; every order keeps the rate in force when it
  was placed.
- **Each shop's balance** is a ledger that is only ever added to. For a delivered package the shop is credited
  its items at its own prices (the store pays for discount codes) and its share of the delivery charge (it sends
  the package itself), and charged the commission. Shops ship with their own couriers, so on a cash order the
  courier keeps the cash and the shop's balance is charged with it: such a shop ends up owing the store its
  commission, which comes off its next card sales or is settled with an adjustment. A refunded return charges the
  shop the refund and gives the commission on it back. If the store moves a delivered package back, its entries
  are reversed by new ones.
- **On hold, then available**: a package's earnings can be paid out once the return window (`RETURN_WINDOW_DAYS`)
  after delivery is over, and not while a return of its items is open.
- **Payouts**: a verified shop adds its bank account (the number is stored encrypted with `FINANCE_DATA_KEY`) and asks for
  part or all of what is available (at least `PAYOUT_MINIMUM`, one request at a time). The amount leaves its
  balance at once. The admins are emailed, send the money by bank transfer and record it with the transfer's
  reference in **Admin → Finance**, or reject it with a reason, which puts the money back. The shop is emailed
  either way, and can cancel a request while it waits. Suspended shops see their balance but can't ask for payouts.
- **Statements**: each shop's **Finance** page lists every movement (sales, commission, cash collected, refunds,
  payouts, adjustments) with when it becomes available, and a statement per calendar month (in `STORE_TIME_ZONE`)
  with opening and closing balances, also as a CSV file. Admins see the same for every shop, the commission the
  store earned, what shops are owed and owe, and can add adjustments (credit or charge, with a reason the shop
  sees).
- **Upgrading**: the seller service no longer uses MongoDB. `docker compose up -d --remove-orphans` stops the old
  MongoDB container, and `docker volume ls` shows its `mongo-data` volume, which can be removed by hand.

### All kinds of products

- **Departments** are the store's sections (for example Women, Men, Electronics, Home & Kitchen) and
  **categories** the types of product. Each category belongs to the departments chosen for it in **Admin →
  Catalog setup** (none: every department), so a product form only offers the categories of the chosen
  department, and the catalog refuses a product filed under a category of another department.
- The storefront's menu shows a department once something is on sale in it, so a new department never leads
  shoppers to an empty page.
- **Brands**: on the product form (admins' and sellers') the brand can be picked or typed. A brand the store
  doesn't have yet is added when the product is saved (an existing one of the same name is reused, whatever the
  case); admins can rename brands or remove unused ones in Catalog setup.
- Sizes and colours are optional, so the same form suits clothes, electronics, groceries or books.

### Saved items, reviews and discount codes

- **Saved items**: signed-in customers tap the heart on a product to keep it on their Saved page (up to 200).
  The list shows live prices and stock; hidden products drop off until they are shown again, and deleted
  products are removed.
- **Reviews**: a customer can rate (1 to 5 stars) and review a product once a package containing it has been
  delivered to them (a refund afterwards doesn't take that away: someone who sent a product back can say why);
  review-service asks the order service before accepting a review. Each delivered item on the customer's order
  page has **Write a review** (or their stars and **Edit your review**), which opens the form on the product
  page. One review per customer and product, which they can edit or delete. Reviews show the reviewer's first name and
  last initial, never the username. Admins can hide a review (it stops counting in the rating) or delete it.
  Products can be sorted by **Top rated**.
- **Discount codes**: admins create percentage or fixed-amount codes with an optional minimum spend, last
  day, total number of uses and a once-per-customer rule (by email and account). A code only reduces the
  items subtotal, never delivery or the cash on delivery fee, and is checked again by discount-service when
  the order is placed. Placing an order takes one use; cancelled orders give it back, and a card checkout that
  is never paid releases its use after 30 minutes. Checking a code is rate limited per address by nginx.

## Running it

Requirements: Docker with Compose v2.

```bash
git clone https://github.com/MuhammadNaeem42/ecommerce-microservices-platform.git
cd ecommerce-microservices-platform
cp .env.example .env     # then fill in the values (see below)
./start-all.sh           # builds and starts everything
```

Open http://localhost:3000. Stop with `./stop-all.sh`. Databases and uploaded images are kept in volumes;
`./stop-all.sh -v` deletes them.

**Upgrading from a version with one shared database:** add the `*_DB_PASSWORD` values from `.env.example` to
your `.env` and start as usual. `db-init` creates the new databases and moves each table, with its data, to
the service that owns it. The move is a rename, so it takes seconds and copies nothing. Back up first:

```bash
docker compose exec -T mysql-db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction \
  --databases ecommerce_app_database' > backup.sql
```

### Becoming an admin

Put your email in `ADMIN_EMAILS` before starting, then create an account with that email (or sign in with
Google). You are an admin from your first sign-in; the account menu shows **Admin panel**. From there you
can make other users admins. The dashboard lists what is left to set up before the store can sell.

### Configuration (`.env`)

| Variable | What it is |
|---|---|
| `STORE_NAME` | Shown in the header, the browser tab and on Stripe receipts |
| `WEB_PORT`, `PUBLIC_URL` | Port to serve on and the address people open |
| `ADMIN_EMAILS` | Comma-separated emails that get admin rights; they are also emailed new seller applications |
| `MYSQL_ROOT_PASSWORD`, `REDIS_PASSWORD` | Database admin credentials, used only inside the compose network |
| `AUTH_DB_PASSWORD`, `CATALOG_DB_PASSWORD`, `ORDER_DB_PASSWORD`, `SELLER_DB_PASSWORD`, `REVIEW_DB_PASSWORD`, `WISHLIST_DB_PASSWORD`, `DISCOUNT_DB_PASSWORD`, `RECOMMENDATION_DB_PASSWORD`, `NOTIFICATION_DB_PASSWORD`, `FINANCE_DB_PASSWORD` | One per service's database user: `openssl rand -hex 24` each (letters, digits, `-` and `_` only) |
| `FINANCE_DATA_KEY` | Encrypts shops' bank account numbers: `openssl rand -base64 48`. Keep it and never change it (numbers saved with another key can't be read). Without it, shops can't add bank details or be paid out. |
| `COMMISSION_PERCENT`, `PAYOUT_MINIMUM` | The standard commission on shops' sales (default 10, used on the first start; then set in Admin → Finance) and the smallest payout a shop can ask for (default 10) |
| `JWT_SECRET` | Random string of 32+ characters: `openssl rand -base64 48` |
| `JWT_EXPIRATION_HOURS` | How long a sign-in lasts (default 24) |
| `INTERNAL_API_KEY` | Random string for service-to-service calls: `openssl rand -hex 24` |
| `STRIPE_SECRET_KEY`, `STRIPE_PUBLISHABLE_KEY` | [Stripe dashboard → Developers → API keys](https://dashboard.stripe.com/test/apikeys). Leave empty to run without card payments. |
| `STRIPE_WEBHOOK_SECRET` (optional) | Signing secret of a webhook endpoint at `<PUBLIC_URL>/api/payment/payment/webhook`, or the value printed by `stripe listen --forward-to localhost:3000/api/payment/payment/webhook` |
| `COD_ENABLED`, `COD_FEE`, `COD_MAX_ORDER_TOTAL`, `COD_MAX_OPEN_ORDERS` | Cash on delivery: on/off (default on), fee per order (default 0), largest order total (0 = no limit), unpaid cash orders per account (default 3) |
| `RETURN_WINDOW_DAYS` | Days after delivery that customers can ask for a return (default 30) |
| `LOW_STOCK_EMAILS` | Comma-separated emails told when stock runs low (default: `ADMIN_EMAILS`) |
| `LOW_STOCK_THRESHOLD` | How many left counts as low, for those emails and the dashboard (default 5) |
| `STORE_TIME_ZONE` | Time zone for dates in emails, for example `America/New_York` (default UTC) |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS` (optional) | Your mail provider's SMTP server, for example port 587 with `SMTP_AUTH=true` and `SMTP_STARTTLS=true`. Left empty, emails go to the Mailpit test mailbox. |
| `MAIL_FROM` | Sender address of customer emails; your mail provider must allow it |
| `MAILPIT_PORT` | Port of the Mailpit test mailbox, opened on this computer only (default 8025) |
| `GOOGLE_AUTH_CLIENT_ID` (optional) | [Google Cloud Console → Credentials](https://console.cloud.google.com/apis/credentials): OAuth client ID of type *Web application* with `PUBLIC_URL` as an authorized JavaScript origin. Without it the Google button is hidden. |

In Stripe test mode, pay with card `4242 4242 4242 4242`, any future expiry date and any CVC. Card
`4000 0000 0000 0002` is always declined.

Good to know:

- Base images use version lines (`eclipse-temurin:25-jre`, `node:26-alpine`, `mysql:8.4`, `nginx:stable-alpine`),
  so rebuilding with `docker compose build --pull` picks up their security patches. Dependabot opens weekly
  pull requests for library and image updates.

- Disabling a user or removing their admin role applies to the authentication service immediately. The other
  services trust the user's token until it expires (`JWT_EXPIRATION_HOURS`). The same goes for a password
  reset: sign-ins made before it stay valid until they expire.
- Links in emails use `PUBLIC_URL`, so set it to the address customers open.
- Product images are stored in the `catalog-uploads` volume and served by the catalog service. Back it up
  together with the MySQL volume.

### Developing without Docker for the front end

Run the services (for example with `docker compose up` and publishing the ports you need, or `./mvnw
spring-boot:run` in each service), then:

```bash
cd client
cp .env.example .env.local   # service host and ports, if not the defaults
npm install
npm run dev                  # http://localhost:3000, proxies /api/* like nginx does
```

## Tests

Each service has tests that run against an in-memory H2 database, with Stripe and the other services mocked,
so nothing else needs to be running:

```bash
cd server/payment-service && ./mvnw verify
cd client && npm test && npm run lint
```

They cover, among other things: server-side pricing, declined cards followed by a retry, automatic refunds
when stock runs out after payment, partial and full refunds, idempotent stock reservation and release, admin
access rules, image upload validation, BCrypt with the upgrade of legacy MD5 hashes, Google sign-in, the
bag's stock and price syncing, stock per size and colour, safe redirects after sign-in, password reset links
(single use, expiry, no hint whether an email has an account), changing a password and voiding older reset links,
the address book and its one default, saved addresses at checkout, order emails and their retries, guest order
tracking (only with the right email, never the address), back-in-stock emails (once per sign-up, per size), size
guides, delivered emails (only for new orders), low-stock emails (once per drop, retried safely), the CSV export
(columns, date range, formula-safe text), marketplace shops (one per account, unique names, approval and
rejection with a reason, suspension that hides a shop's products and reinstatement that restores only what was on
sale, sellers changing only their own products, emails retried with the same key), orders split into a package
per seller (discount shares, cash per package, rejecting a package taking it off the bill or refunding it and
restocking it once, the last one cancelling the order, sellers seeing only their own packages), marketplace money
(commission by shop, category or standard rate at the rate of the order's day, card and cash packages, resends that
change nothing, returns holding earnings, refunds and reversals, bank numbers encrypted at rest, payouts asked for,
cancelled, rejected and paid with their emails, monthly statements and a formula-safe CSV), returns (the
window, quantities, approval, refunds that are never sent twice, restocking only what the order took), verified-buyer
reviews and moderation (also after a refund, and which items a customer has reviewed), categories per department
and brands added by name, saved items, discount code limits and holds, and the retries between services (order
events, ratings, product deletions).

## API overview

Paths as seen by the browser (nginx adds the `/api/<service>` prefix).

- **Auth** `GET /api/auth/auth/config`, `POST /api/auth/auth/signup`, `POST /api/auth/auth/login`,
  `POST /api/auth/auth/google`, `GET|PATCH /api/auth/auth/me`, `POST /auth/me/password`,
  `GET|POST /auth/me/addresses`, `PUT|DELETE /auth/me/addresses/{id}`, `POST /api/auth/auth/password/forgot`,
  `POST /api/auth/auth/password/reset`; admin: `GET /api/auth/admin/users`,
  `GET /api/auth/admin/users/stats`, `PATCH /api/auth/admin/users/{id}`
- **Catalog** `GET /api/catalog/home`, `/navigation`, `/products` (filters `department`, `category`, `brand`,
  `price`, `sizes`, `colors`, `q`, `seller` (a shop's address name)), `/products/{id}`, `/products/lookup?ids=`, `/filters`, `/search-terms`, `/recommendations?basedOn=&exclude=&limit=`,
  `POST /api/catalog/stock-alerts`; sellers (signed in, own products only): `GET|POST /seller/products`,
  `GET|PUT|DELETE /seller/products/{id}`, `GET /seller/departments|categories|brands`, `POST /seller/uploads`;
  admin: CRUD on `/admin/departments|categories|brands|products|banners` (`/admin/products?seller=` `store`,
  `shops` or a shop's id), `PUT /admin/categories/{id}/size-guide`, `GET /admin/inventory`, `POST /admin/uploads`
- **Reviews** `GET /api/reviews/products/{id}/reviews`; signed in: `GET|PUT|DELETE /products/{id}/reviews/mine`, `GET /reviews/mine?productIds=` (which of these you reviewed);
  admin: `GET /admin/reviews`, `PATCH|DELETE /admin/reviews/{id}`
- **Saved items** (signed in) `GET /api/wishlist/items`, `PUT|DELETE /items/{productId}`
- **Discounts** `POST /api/discounts/check`; admin: `GET|POST /admin/discounts`, `PUT|DELETE /admin/discounts/{id}`
- **Recommendations** `GET /api/recommendations/bought-together?productIds=&limit=`
- **Emails** admin: `GET /api/notifications/admin/emails` (`status`, `q`), `GET /admin/emails/summary`,
  `GET /admin/emails/{id}`, `POST /admin/emails/{id}/retry`
- **Search** `GET /api/search/suggestions?q=`
- **Payment** `GET /api/payment/payment/config`, `POST /api/payment/payment/intent`,
  `POST /api/payment/payment/confirm`, `POST /api/payment/payment/cash-on-delivery`,
  `POST /api/payment/payment/webhook`, `POST /api/payment/orders/track`, `GET /api/payment/orders`, `GET /api/payment/orders/{id}`,
  `POST /api/payment/orders/{id}/cancel`, `GET|POST /orders/{id}/returns`, `POST /orders/{id}/returns/{returnId}/withdraw`;
  sellers (signed in, own packages only): `GET /api/payment/seller/orders` (`show` ALL, OPEN, NEW, ACCEPTED,
  PACKED, SHIPPED, DELIVERED or CLOSED; `q`), `GET /seller/orders/counts`, `GET /seller/orders/{id}`,
  `POST /seller/orders/{id}/accept|pack|ship|deliver|reject`, `GET /seller/customers` (`q`), `GET /seller/sales?days=`;
  admin: `GET /api/payment/admin/orders` (`seller`: `store`, `shops` or a shop's id), `GET /admin/orders/{id}`,
  `PATCH /admin/orders/{id}/fulfillment` (every package), `PATCH /admin/orders/{id}/packages/{packageId}`,
  `POST /admin/orders/{id}/packages/{packageId}/reject`,
  `POST /admin/orders/{id}/refunds`, `POST /admin/orders/{id}/cancel`, `POST /admin/orders/{id}/cash-received`,
  `GET /admin/orders/export` (the list's filters, `kind` ORDERS or ITEMS, `from`, `to`, `timeZone`; CSV),
  `GET /admin/stats`, `GET /admin/returns` (`status`, `orderId`, `q`), `GET /admin/returns/counts`,
  `GET /admin/returns/{id}`, `POST /admin/returns/{id}/approve|reject|refund`
- **Sellers** `GET /api/seller/shops/{shop}`; signed in: `GET|POST|PUT /api/seller/sellers/me` (your shop, apply
  or apply again, edit); admin: `GET /api/seller/admin/sellers` (`status`, `q`), `GET /admin/sellers/counts`,
  `GET /admin/sellers/{id}`, `POST /admin/sellers/{id}/approve|reject|suspend|reinstate`; shop page, holiday and
  verification (signed in, your shop): `PUT /sellers/me/profile`, `PUT|DELETE /sellers/me/holiday`,
  `POST /sellers/me/documents` (multipart `file`, `kind`), `DELETE /sellers/me/documents/{id}`,
  `GET /sellers/me/documents/{id}/file`, `POST /sellers/me/verification`; admin: `POST /admin/sellers/{id}/verify`,
  `POST /admin/sellers/{id}/verification/reject`, `GET /admin/sellers/{id}/documents/{documentId}/file`
- **Finance** sellers (signed in, own shop only): `GET /api/finance/seller/finance` (balance and rates),
  `GET /seller/finance/entries` (`type`), `GET /seller/finance/statement?month=` and `/statement.csv`,
  `PUT /seller/finance/bank-account`, `GET|POST /seller/finance/payouts`, `POST /seller/finance/payouts/{id}/cancel`;
  admin: `GET /api/finance/admin/finance/summary?days=`, `GET /admin/finance/sellers` (`q`),
  `GET /admin/finance/sellers/{id}`, `/entries`, `/statement`, `/statement.csv`, `POST /admin/finance/sellers/{id}/adjustments`,
  `GET /admin/finance/payouts` (`status`), `GET /admin/finance/payouts/counts`, `GET /admin/finance/payouts/{id}`,
  `POST /admin/finance/payouts/{id}/paid|reject`, `GET /admin/finance/commission`,
  `PUT /admin/finance/commission/standard`, `PUT|DELETE /admin/finance/commission/categories/{id}`,
  `PUT|DELETE /admin/finance/commission/sellers/{id}`

## Contributing

Bug reports, ideas and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for how to run the
tests and what a pull request needs.

## License

[MIT](LICENSE). You can use, change and share this code, including in commercial projects, as long as you
keep the copyright and license notice.

## Credits

This project started in 2022 from Ujjaval Desai's
[spring-boot-react-ecommerce-app](https://github.com/ujjavaldesai07/spring-boot-react-ecommerce-app),
which provided the original idea, service layout and storefront. That code has since been rewritten here:
the services, the React client, the admin panel, payments and the deployment are new.
