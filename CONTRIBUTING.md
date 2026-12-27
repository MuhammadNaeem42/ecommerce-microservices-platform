# Contributing

Thanks for helping. Bug reports, ideas and pull requests are all welcome.

## Reporting a bug or asking for a feature

Open an issue and say what you did, what you expected and what happened instead. Include logs from
`docker compose logs <service>` when a service misbehaves. Never paste real keys, passwords or the contents of
your `.env` file.

If you find a security problem, do not open a public issue. Contact the maintainer through their GitHub
profile and wait for a fix before sharing details.

## Working on the code

1. Fork the repository and create a branch from `main`.
2. Copy `.env.example` to `.env`, fill in the required values and start everything with `docker compose up -d --build`.
   The store opens at http://localhost:3000. See the README for creating an admin account.
3. Make your change, with tests for new behaviour.
4. Run the checks for whatever you touched:

   ```bash
   # a Java service (Java 25), for example the payment service
   cd server/payment-service && ./mvnw verify

   # the React client (Node 26)
   cd client && npm ci && npm run lint && npm test && npm run build
   ```

5. Open a pull request that explains what changed and why. CI runs the same checks.

## Guidelines

- Keep the store real: no hard-coded products, prices or sample data. Everything a shopper sees comes from
  the database through the admin panel.
- Prices and stock are always checked on the server. Never trust a price sent by the browser.
- Keep pull requests focused on one change; small ones are reviewed faster.
- Write messages and UI text in plain language, as the rest of the app does.

By contributing, you agree that your contribution is licensed under the [MIT License](LICENSE).
