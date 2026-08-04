# ERPNext synchronization lifecycle

## Products and inventory

- The merchant previews sellable ERPNext `Item` records and explicitly selects the items to import.
- Each imported item receives a durable local-to-remote mapping. Imported products start as `Draft` so an ERP import cannot accidentally publish storefront content.
- Platform inventory is initialized from ERPNext's date-aware stock balance minus reserved quantity, so future-dated receipts are never sold early.
- A refresh never silently overwrites product details changed on both sides. The mapping is marked as a conflict for merchant review.
- Inventory refresh is blocked only while an ERPNext order operation is actively pending, processing or scheduled for retry. Terminal failures remain auditable without creating a recovery deadlock.

## Order lifecycle

1. Storefront checkout locks the selected product rows, validates stock and decrements platform inventory in the same database transaction.
2. If every order item is mapped to ERPNext, that transaction also creates an ERPNext outbox record. Checkout does not wait for ERPNext.
3. The worker finds or creates the ERPNext Sales Order using `PLATFORM-{merchantId}-{orderId}` as its idempotency reference, then submits it. Submission reserves ERPNext inventory and reduces available-to-sell stock without prematurely changing the stock ledger.
4. Marking a platform order `Completed` queues fulfillment. The worker creates and submits a linked ERPNext Delivery Note, which changes actual ERPNext stock.
5. Marking platform payment `Paid` queues billing. The worker uses ERPNext's native mapper to create and submit a linked Sales Invoice from the Delivery Note when available, or from the Sales Order when payment happens before delivery.
6. The worker then uses ERPNext's native payment mapper to create and submit a Payment Entry allocated to that invoice. Synchronization is only complete after the invoice has zero outstanding balance.
7. Fulfillment and billing are represented as independent desired outcomes, so rapid or reversed status updates cannot overwrite one another.
8. Platform cancellation/refund restores local stock once and queues ERP cancellation. Payment Entry, Sales Invoice, Delivery Note and Sales Order are cancelled in dependency order so ERPNext unwinds cash, accounting and inventory safely.

## Failure handling

- Remote calls run outside checkout and merchant update requests.
- Pending work is stored in PostgreSQL and retried with exponential backoff for temporary availability, rate-limit and authentication failures.
- Job claiming uses pessimistic database locking and a processing lease so multiple application instances do not normally process the same row concurrently.
- Every Sales Order, Sales Invoice and Payment Entry create operation first searches by its deterministic platform reference and linked invoice, and every returned remote document ID is persisted before submission.
- Permanent failures remain visible through the order-sync status endpoint and can be retried explicitly after the ERPNext configuration or permissions are corrected.

## Required ERPNext permissions

The connected ERPNext user needs read access to `Item`, `Bin`, `Company`, `Warehouse`, `Account`, `Mode of Payment`, `Customer`, `Sales Order`, `Delivery Note`, `Sales Invoice`, and `Payment Entry`, plus create/submit/cancel access for the documents the platform manages.

The merchant must select an active ERPNext company, stock warehouse, mode of payment and Bank/Cash receiving account. The backend revalidates these choices against the connected account's ERPNext permissions and stores only the selected document names and account currency.
