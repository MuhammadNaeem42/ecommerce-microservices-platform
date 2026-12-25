# E-commerce Microservices Platform

An online clothing store built as Spring Boot microservices with a React front end. Customers browse and
search a catalog of about 1,100 products, filter and sort them, keep a shopping bag, sign in with a password
or with Google, and pay by card through Stripe. Every order is priced on the server and stored with its
Stripe payment details.

## Architecture

| Service | Port | Storage | What it does |
|---|---|---|---|
| `client` (React) | 3000 | – | Store front: home page, catalog, filters, search, bag, checkout, order history |
| `authentication-service` | 7000 | MySQL | Sign-up, password sign-in (BCrypt), Google sign-in, issues JWTs |
| `common-data-service` | 9000 | MySQL, Redis | Product catalog, categories, filters, home page data; seeds the catalog on first start |
| `search-suggestion-service` | 10000 | in memory | Type-ahead search suggestions built from the catalog |
| `payment-service` | 9050 | MySQL | Prices the cart, creates Stripe PaymentIntents, verifies payments, stores orders, order history |
| `seller-account-service` | 7500 | MySQL, MongoDB | Seller accounts, seller reviews and ratings, buyer-seller messages, notifications |

The services share one JWT signing secret: the authentication service issues the token, and the payment and
seller services verify it to know who the user is.

### Checkout flow

1. The browser sends the cart (product ids and quantities), the shipping address and the shipping option to
   `POST /payment/intent`. It never sends a price.
2. The payment service reads each product's price from the catalog, adds the shipping charge, stores a
   `PENDING_PAYMENT` order and creates a Stripe PaymentIntent for that total.
3. Stripe.js (Stripe Elements) confirms the card directly with Stripe; card numbers never reach our servers.
4. The browser calls `POST /payment/confirm`. The payment service retrieves the PaymentIntent from Stripe and
   marks the order `PAID` only if Stripe reports it succeeded for exactly the order total.
5. Optionally, Stripe webhooks (`POST /payment/webhook`, signature-verified) update orders whose outcome
   arrives later.

## Running it

Requirements: Docker with Compose v2.

```bash
git clone https://github.com/MuhammadNaeem42/ecommerce-microservices-platform.git
cd ecommerce-microservices-platform
cp .env.example .env     # then fill in the values (see below)
./start-all.sh           # builds and starts everything
```

Open http://localhost:3000. Stop with `./stop-all.sh` (database volumes are kept; `./stop-all.sh -v` deletes them).

### Configuration (`.env`)

| Variable | Where to get it |
|---|---|
| `JWT_SECRET` | Any random string of 32+ characters, e.g. `openssl rand -base64 48` |
| `STRIPE_SECRET_KEY`, `REACT_APP_STRIPE_PUBLISH_KEY` | [Stripe dashboard → Developers → API keys](https://dashboard.stripe.com/test/apikeys) (use test mode) |
| `STRIPE_WEBHOOK_SECRET` (optional) | Signing secret of a webhook endpoint, or the value printed by `stripe listen --forward-to localhost:9050/payment/webhook` |
| `GOOGLE_AUTH_CLIENT_ID` (optional) | [Google Cloud Console → Credentials](https://console.cloud.google.com/apis/credentials): OAuth client ID of type *Web application*, with `http://localhost:3000` as an authorized JavaScript origin. Without it the Google button is hidden. |
| `INTERNAL_API_KEY` | Any random string; lets services post seller notifications |

In Stripe test mode, pay with card `4242 4242 4242 4242`, any future expiry date and any CVC. Card
`4000 0000 0000 0002` is always declined, which shows the failed-payment path.

## Tests

Each service has tests that run against an in-memory H2 database, so no other containers are needed:

```bash
cd server/payment-service && ./mvnw verify
```

They cover, among other things: server-side pricing and rejection of mismatched Stripe amounts, declined
cards followed by a successful retry, order ownership, BCrypt and the upgrade of legacy MD5 password hashes,
Google ID-token sign-in, idempotent catalog seeding, and seller ownership rules.

## API overview

- **Auth** `POST /signup`, `POST /authenticate` (HTTP Basic → JWT), `POST /signin-using-google-auth`
- **Catalog** `GET /home`, `GET /tabs`, `GET /products?q=...`, `GET /products?product_id=1,2`, `GET /filter?q=...`
- **Search** `GET /search-suggestion?q=...`, `GET /default-search-suggestion`
- **Payment** `POST /payment/intent`, `POST /payment/confirm`, `POST /payment/webhook`, `GET /orders`, `GET /orders/{id}`
- **Seller** `POST /sellers`, `GET /sellers/me`, `GET|PUT /sellers/{id}`, `GET|POST /sellers/{id}/reviews`,
  `GET|POST /sellers/{id}/messages`, `GET /sellers/{id}/notifications`, `POST /sellers/{id}/notifications` (internal key)

## Credits

This project started from Ujjaval Desai's open-source
[spring-boot-react-ecommerce-app](https://github.com/ujjavaldesai07/spring-boot-react-ecommerce-app),
which provided the original catalog, search and storefront code. Product images in the seed data are hosted
on Cloudinary by that project.
