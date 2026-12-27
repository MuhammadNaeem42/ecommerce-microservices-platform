# E-commerce Microservices Platform

An online clothing store built as Spring Boot microservices with a React front end and a full admin panel.
The store starts empty: admins create departments, categories, brands and products (with uploaded photos),
set prices and stock, and arrange the home page. Customers browse, filter and search the catalog, keep a
bag, save products for later, sign in with a password or with Google, and pay by card through Stripe or in
cash on delivery, with discount codes. They get recommendations from real orders and from what they viewed,
can cancel an order until it is being prepared, and can rate and review what was delivered to them. Admins
ship, refund and cancel orders, record cash payments, create discount codes, moderate reviews, manage user
accounts and follow sales on a dashboard.

Nothing is faked: there is no sample catalog, and every price is read from the catalog on the server
when an order is placed.

## Stack

- **Backend:** Java 25, Spring Boot 4.2, Spring Security 7, Spring Data JPA, MySQL 8.4, Redis 8 (catalog cache),
  MongoDB 8 (seller service), Stripe Java SDK, JJWT
- **Frontend:** React 19, Vite 8, MUI 9 with MUI X Charts, Redux Toolkit (RTK Query), React Router 8,
  React Hook Form, Stripe Elements
- **Runtime:** Docker Compose, with nginx serving the app and routing `/api/*` to the services

## Architecture

| Service | Port (internal) | Storage | What it does |
|---|---|---|---|
| `web` (React + nginx) | 80, published as `WEB_PORT` (3000) | – | Storefront and admin panel; proxies `/api/<service>/` to the services below |
| `authentication-service` | 7000 | MySQL | Sign-up, password sign-in (BCrypt), Google sign-in, JWTs, admin user management |
| `common-data-service` | 9000 | MySQL, Redis, disk volume | Catalog, filters, home page, banners, image uploads, stock reservations |
| `payment-service` | 9050 | MySQL | Checkout with Stripe, orders, fulfilment, refunds, cancellations, sales stats |
| `search-suggestion-service` | 10000 | in memory | Type-ahead suggestions, rebuilt from the catalog every 10 seconds |
| `seller-account-service` | 7500 | MySQL, MongoDB | Seller accounts, reviews, buyer–seller messages, notifications (API only) |

Only the `web` container is published. The browser talks to one origin, and nginx forwards
`/api/auth/`, `/api/catalog/`, `/api/payment/`, `/api/search/` and `/api/seller/` to the matching service.
The services share one JWT signing secret: the authentication service issues tokens, and the other services
verify them. Service-to-service calls (payment → catalog stock) use `INTERNAL_API_KEY`, and nginx blocks
`/internal/` paths from outside.

### Checkout and stock

1. The browser sends the bag (product ids and quantities), the delivery address and the delivery option. It
   never sends a price.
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
  placed orders, most shared orders first. Abandoned checkouts, cancelled orders and full refunds are left
  out, and only product ids leave the payment service.
- **You may also like / Recommended for you / You might also like** (product page, home page, bag): products
  for sale that share a category (3 points), brand (2) or, alongside one of those, department (1) with what
  the shopper viewed, ordered or has in the bag. The most recently viewed product counts most. Out-of-stock
  and hidden products are never suggested.
- **Recently viewed**: kept in the browser only (last 20 products), with a button to clear it.

### Saved items, reviews and discount codes

- **Saved items**: signed-in customers tap the heart on a product to keep it on their Saved page (up to 200).
  The list shows live prices and stock; hidden products drop off until they are shown again, and deleted
  products are removed.
- **Reviews**: a customer can rate (1 to 5 stars) and review a product once an order containing it has been
  delivered and not fully refunded; the catalog asks the payment service before accepting a review. One
  review per customer and product, which they can edit or delete. Reviews show the reviewer's first name and
  last initial, never the username. Admins can hide a review (it stops counting in the rating) or delete it.
  Products can be sorted by **Top rated**.
- **Discount codes**: admins create percentage or fixed-amount codes with an optional minimum spend, last
  day, total number of uses and a once-per-customer rule (by email and account). A code only reduces the
  items subtotal, never delivery or the cash on delivery fee, and is checked again on the server when the
  order is placed. Uses are counted from the orders themselves: cancelled orders give their use back, and a
  card checkout being paid holds a use for 30 minutes. Checking a code is rate limited per address by nginx.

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

### Becoming an admin

Put your email in `ADMIN_EMAILS` before starting, then create an account with that email (or sign in with
Google). You are an admin from your first sign-in; the account menu shows **Admin panel**. From there you
can make other users admins. The dashboard lists what is left to set up before the store can sell.

### Configuration (`.env`)

| Variable | What it is |
|---|---|
| `STORE_NAME` | Shown in the header, the browser tab and on Stripe receipts |
| `WEB_PORT`, `PUBLIC_URL` | Port to serve on and the address people open |
| `ADMIN_EMAILS` | Comma-separated emails that get admin rights |
| `MYSQL_*`, `REDIS_PASSWORD` | Database credentials, used only inside the compose network |
| `JWT_SECRET` | Random string of 32+ characters: `openssl rand -base64 48` |
| `JWT_EXPIRATION_HOURS` | How long a sign-in lasts (default 24) |
| `INTERNAL_API_KEY` | Random string for service-to-service calls: `openssl rand -hex 24` |
| `STRIPE_SECRET_KEY`, `STRIPE_PUBLISHABLE_KEY` | [Stripe dashboard → Developers → API keys](https://dashboard.stripe.com/test/apikeys). Leave empty to run without card payments. |
| `STRIPE_WEBHOOK_SECRET` (optional) | Signing secret of a webhook endpoint at `<PUBLIC_URL>/api/payment/payment/webhook`, or the value printed by `stripe listen --forward-to localhost:3000/api/payment/payment/webhook` |
| `COD_ENABLED`, `COD_FEE`, `COD_MAX_ORDER_TOTAL`, `COD_MAX_OPEN_ORDERS` | Cash on delivery: on/off (default on), fee per order (default 0), largest order total (0 = no limit), unpaid cash orders per account (default 3) |
| `GOOGLE_AUTH_CLIENT_ID` (optional) | [Google Cloud Console → Credentials](https://console.cloud.google.com/apis/credentials): OAuth client ID of type *Web application* with `PUBLIC_URL` as an authorized JavaScript origin. Without it the Google button is hidden. |

In Stripe test mode, pay with card `4242 4242 4242 4242`, any future expiry date and any CVC. Card
`4000 0000 0000 0002` is always declined.

Good to know:

- Base images use version lines (`eclipse-temurin:25-jre`, `node:26-alpine`, `mysql:8.4`, `nginx:stable-alpine`),
  so rebuilding with `docker compose build --pull` picks up their security patches. Dependabot opens weekly
  pull requests for library and image updates.

- Disabling a user or removing their admin role applies to the authentication service immediately. The other
  services trust the user's token until it expires (`JWT_EXPIRATION_HOURS`).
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

Each service has tests that run against an in-memory H2 database with Stripe mocked, so nothing else needs to
be running:

```bash
cd server/payment-service && ./mvnw verify
cd client && npm test && npm run lint
```

They cover, among other things: server-side pricing, declined cards followed by a retry, automatic refunds
when stock runs out after payment, partial and full refunds, idempotent stock reservation and release, admin
access rules, image upload validation, BCrypt with the upgrade of legacy MD5 hashes, Google sign-in, the
bag's stock and price syncing, safe redirects after sign-in, verified-buyer reviews and moderation, saved
items, and discount code limits.

## API overview

Paths as seen by the browser (nginx adds the `/api/<service>` prefix).

- **Auth** `GET /api/auth/auth/config`, `POST /api/auth/auth/signup`, `POST /api/auth/auth/login`,
  `POST /api/auth/auth/google`, `GET /api/auth/auth/me`; admin: `GET /api/auth/admin/users`,
  `GET /api/auth/admin/users/stats`, `PATCH /api/auth/admin/users/{id}`
- **Catalog** `GET /api/catalog/home`, `/navigation`, `/products`, `/products/{id}`, `/products/lookup?ids=`,
  `/filters`, `/search-terms`, `/recommendations?basedOn=&exclude=&limit=`, `GET /products/{id}/reviews`;
  signed in: `GET|PUT|DELETE /products/{id}/reviews/mine`, `GET /wishlist`, `PUT|DELETE /wishlist/{productId}`;
  admin: CRUD on `/admin/departments|categories|brands|products|banners`, `GET /admin/inventory`,
  `POST /admin/uploads`, `GET /admin/reviews`, `PATCH|DELETE /admin/reviews/{id}`
- **Search** `GET /api/search/suggestions?q=`
- **Payment** `GET /api/payment/payment/config`, `POST /api/payment/payment/intent`,
  `POST /api/payment/payment/confirm`, `POST /api/payment/payment/cash-on-delivery`,
  `POST /api/payment/payment/webhook`, `GET /api/payment/orders`, `GET /api/payment/orders/{id}`,
  `POST /api/payment/orders/{id}/cancel`, `GET /api/payment/recommendations/bought-together?productIds=`,
  `POST /api/payment/payment/discounts/check`;
  admin: `GET /api/payment/admin/orders`, `GET /admin/orders/{id}`, `PATCH /admin/orders/{id}/fulfillment`,
  `POST /admin/orders/{id}/refunds`, `POST /admin/orders/{id}/cancel`, `POST /admin/orders/{id}/cash-received`,
  `GET /admin/stats`, `GET|POST /admin/discounts`, `PUT|DELETE /admin/discounts/{id}`
- **Seller** `POST /api/seller/sellers`, `GET /sellers/me`, `GET|PUT /sellers/{id}`, `GET|POST /sellers/{id}/reviews`,
  `GET|POST /sellers/{id}/messages`, `GET /sellers/{id}/notifications`, `POST /sellers/{id}/notifications`
  (internal key)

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
