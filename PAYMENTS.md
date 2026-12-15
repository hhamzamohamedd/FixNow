# FixNow payments

## In-app demo checkout

The default mode is `fixnow.payment.mode=demo`. Restart FixNow after changing modes. Paymob checkout and its callback handlers are inactive in demo mode. Use a separate demo database for coursework. Demo bookings affect the same job and earnings reports as other bookings in that database.

1. From the customer dashboard, open **Add demo card**, or create a service request.
2. Pick Visa or Mastercard to fill the sample fields. Use only the supplied test values. The browser submits a card identifier (VISA or MASTERCARD), never a card number, expiry or security code.
3. Choose **Save this demo card for next time** if desired. Review the amount, confirm and open the receipt. The wallet stores one sample choice per customer. Removing it keeps past receipts.
4. At final payment, choose 1–5 stars or explicitly skip the review. Ratings of 4 or 5 and skipped reviews release the simulated net payout immediately. For 1–3 stars, open Technician payouts on the admin dashboard to approve the held amount. The original checkout rating controls the decision even if a review is later edited or removed. Reviews submitted after skipping affect ratings only. Never send real money for a demo receipt.

Customers pay 50% before matching. When the assigned technician completes the job, the customer confirms the remaining balance using a saved or new demo card. Each payment gets a receipt. Technicians earn their share only after both payments and completion. Existing full-payment bookings keep their original terms. Set `fixnow.commission-percent=25` in application.properties to change the whole percentage used for new bookings. Each booking keeps its own rate.

For a 500 EGP booking at 25%, the customer pays 250 EGP at booking and 250 EGP after completion. After final payment FixNow earns 125 EGP and the technician earns 375 EGP. The hold is internal accounting. Recording a transfer does not move money.

The admin report uses inclusive Cairo dates. Collections count each installment when confirmed. Commission and technician earnings count the entire split on the later of completion and full payment. Older undated jobs are omitted.

## Optional Paymob test setup (disabled)

To switch back, uncomment the Paymob lines in `src/.env` and `src/main/resources/application.properties`, set `fixnow.payment.mode=paymob`, and restart. Keep credentials in the ignored local environment file. Demo cards cannot be used at Paymob.

Use test credentials for coursework. Set PAYMOB_INTEGRATION_ID for a standalone card payment, PAYMOB_HMAC_SECRET and PAYMOB_CALLBACK_URL. For the legacy test checkout in a browser on the same computer as FixNow, set PAYMOB_CALLBACK_URL to http://localhost:8080/payment/paymob/callback and restart the app. If an old checkout redirects to a stale address, use Check payment status from the dashboard before paying again. Localhost cannot receive server notifications. For webhooks and saved cards use a public HTTPS URL ending in /payment/paymob/callback for transaction notifications, card tokens and browser returns.

* For Unified Checkout set PAYMOB_SECRET_KEY and PAYMOB_PUBLIC_KEY. Enable saved cards with Paymob. Opt in on FixNow and save the card on Paymob. The signed token notification links one reusable token to the customer. The next checkout can offer that card. Forgetting it clears the local token for future checkouts. A checkout already issued can remain active for an hour.
* Without both keys the legacy iframe uses PAYMOB_API_KEY and PAYMOB_IFRAME_ID and has no saved-card option.

Use test cards only. Before live deployment enable CSRF protection for customer and admin forms, disable the H2 console, protect stored tokens and checkout URLs with encryption, and add provider reconciliation for expired attempts, failed payments, refunds and disputes.
