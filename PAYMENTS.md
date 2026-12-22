# FixNow payments

## Paymob checkout

New bookings require a 50% deposit before matching. After the technician completes the job, the customer pays the remaining balance through a separate Paymob order. Existing full-payment bookings keep their original terms. Each booking keeps its commission rate.

An active checkout can be resumed. After expiry, check payment status rather than starting another order. A verified decline allows a retry. If the status remains uncertain, reconcile the order in Paymob before collecting money again.

For a 500 EGP booking at 25%, the customer pays 250 EGP at booking and 250 EGP after completion. After final payment FixNow earns 125 EGP and the technician earns 375 EGP. The hold is internal accounting. Recording a transfer does not move money.

The admin report uses inclusive Cairo dates. Collections count each installment when confirmed. Commission and technician earnings count the entire split on the later of completion and full payment. Older undated jobs are omitted.

## Paymob setup

Set credentials in the ignored local `src/.env` file or environment and restart FixNow. Configure both processed and response callbacks for the integration in the Paymob dashboard. Use the same URL as PAYMOB_CALLBACK_URL. Set PAYMOB_API_KEY for payment status inquiries.

Use test credentials for coursework. Set PAYMOB_INTEGRATION_ID for a standalone card payment, PAYMOB_HMAC_SECRET and PAYMOB_CALLBACK_URL. For the legacy test checkout in a browser on the same computer as FixNow, set PAYMOB_CALLBACK_URL to http://localhost:8080/payment/paymob/callback and restart the app. If an old checkout redirects to a stale address, use Check payment status from the dashboard before paying again. Localhost cannot receive server notifications. For webhooks and saved cards use a public HTTPS URL ending in /payment/paymob/callback for transaction notifications, card tokens and browser returns.

* For Unified Checkout set PAYMOB_SECRET_KEY and PAYMOB_PUBLIC_KEY. Enable saved cards with Paymob. Opt in on FixNow and save the card on Paymob. The signed token notification links one reusable token to the customer. The next checkout can offer that card. Forgetting it clears the local token for future checkouts. A checkout already issued can remain active for an hour.
* Without both keys the legacy iframe uses PAYMOB_API_KEY and PAYMOB_IFRAME_ID and has no saved-card option.

Use test cards only. Before live deployment enable CSRF protection for customer and admin forms, disable the H2 console, protect stored tokens and checkout URLs with encryption, and add provider reconciliation for expired attempts, failed payments, refunds and disputes.
