# Payflow — Payment Orchestrator Demo UI

A lightweight React dashboard for the existing Payment Orchestrator project. It uses the current Payment Service API contract and does not modify either backend service.

## What works with the current backend

- Create payment: `POST /payment`
- Poll status: `GET /payment/{paymentId}`
- Re-submit the same idempotency key and payload to demonstrate an existing payment response.
- Change the amount while keeping the same idempotency key to demonstrate HTTP 409.
- Automatically poll every 2 seconds until `SUCCESS` or `FAILED` (up to 90 seconds).
- Keep a small recent-payment list in browser local storage.

The request uses the existing DTO fields: `userId`, `amount` (whole-number `Long`), `receiverContactNumber`, `idempotencyKey`, and `currency`.

## Run locally

Prerequisites: Node.js 20+ and the existing backend/infrastructure running.

1. Start Kafka, MongoDB and Redis from the project root:

   ```bash
   docker compose up -d
   ```

2. Start Transaction Service (port 8081) and Payment Service (port 8085), as usual.
3. In this folder:

   ```bash
   npm install
   npm run dev
   ```

4. Open the local URL printed by Vite (normally `http://localhost:5173`).

Vite proxies `/api/*` to `http://localhost:8085/*`, avoiding local browser CORS configuration.

## Deploy frontend to Netlify

The frontend can be deployed as a static site, but **Netlify cannot reach a backend running on your laptop**. For a public demo, deploy the backend to a reachable host first, then:

- Set Netlify build command to `npm run build`.
- Set publish directory to `dist`.
- Set environment variable `VITE_API_BASE_URL` to the public Payment Service base URL (for example `https://your-api.example.com`).
- Configure CORS in Payment Service to allow your Netlify site origin.

Do not expose database, Kafka or Redis ports publicly. Only expose the API through an appropriately secured backend/reverse proxy.

## Current API limitation

The current Transaction Service has no HTTP read endpoint for transaction records. Provider name, provider transaction ID and response message are persisted in MongoDB, but the UI cannot fetch them without adding a read-only endpoint. The dashboard calls this out rather than inventing an endpoint.

## Notes

- This is a demonstration UI for simulated providers; no real money is moved.
- Payment history is stored only in the browser's local storage.
- The UI does not change payment orchestration or persistence logic.
