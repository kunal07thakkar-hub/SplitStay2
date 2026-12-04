SPLITSTAY PHASE 3 — RENT MANAGEMENT

Target project: D:\SplitStayNative
Branch/source reviewed: GitHub master
Firebase project: splitstay-7b551
Firebase plan: Spark only

FILES

Copy the contents of this package into the project root, preserving the app/ folder paths. The package contains complete replacements for:
- app/src/main/java/com/splitstay/app/navigation/AppRoutes.kt
- app/src/main/java/com/splitstay/app/navigation/AppNavigation.kt
- app/src/main/java/com/splitstay/app/navigation/StudentNavGraph.kt
- app/src/main/java/com/splitstay/app/navigation/OwnerNavGraph.kt
- app/src/main/java/com/splitstay/app/student/presentation/StudentDashboardScreen.kt

New source files:
- app/src/main/java/com/splitstay/app/rent/data/RentModels.kt
- app/src/main/java/com/splitstay/app/rent/data/RentCycleCalculator.kt
- app/src/main/java/com/splitstay/app/rent/data/RentRepository.kt
- app/src/main/java/com/splitstay/app/rent/presentation/RentViewModel.kt
- app/src/main/java/com/splitstay/app/rent/presentation/RentManagementScreens.kt

Test:
- app/src/test/java/com/splitstay/app/rent/data/RentCycleCalculatorTest.kt

FIRESTORE RULES

The existing firestore.rules file is intentionally not replaced wholesale. Copy these two files to the project root:
- apply_rent_rules.ps1
- firestore.rent.rules.addendum

Open PowerShell in D:\SplitStayNative and run:
  .\apply_rent_rules.ps1

The script checks for the expected insertion point, refuses to insert twice, creates firestore.rules.phase3-backup, and inserts the rent subcollection rules into the existing bookings/{bookingId} match. Review the resulting firestore.rules before deploying. Then run:
  firebase deploy --only firestore:rules

RENT RULES IMPLEMENTED

- Calendar-month cycles, from the 1st through the last day.
- First month prorated from the move-in date, inclusive. Its due date is the move-in date; grace runs through four days after it.
- Later months due on the 1st, with grace through the 5th. Unpaid balances become overdue from the 6th.
- Proration uses actual calendar days and rounds to two decimal places.
- Final month prorated through the approved/actual move-out date.
- Extension or move-out date changes recalculate affected rent cycles. Verified payments are preserved; excess paid amounts become visible credits. Cycles after an earlier final move-out date are voided while preserving payment history.
- Partial payments are supported. Every UTR submission remains pending until the owner manually verifies it.
- Duplicate UTRs are blocked within the same rent cycle.
- No automatic late fee, automatic paid status, automatic refund, payment gateway, Cloud Function, scheduled job, or Firebase Blaze dependency.
- The verified booking token is non-refundable and is credited against rent, starting with the first month. If the first month's prorated rent is less than the token, the unused credit carries forward month by month until used or the stay ends. It is never paid out as a refund. If the student cancels after paying the token, the bed is released but the token remains non-refundable and no rent cycles are generated for the cancelled booking.
- Each rent cycle stores gross rent due, token credit applied, verified rent payments, and remaining balance separately. This prevents token credit from being counted as a second rent payment.

TOKEN ADJUSTMENT EXAMPLES

- First month rent ₹5,483.87; token ₹1,000.00 → token applied ₹1,000.00; first-month balance ₹4,483.87.
- First month rent ₹645.16; token ₹1,000.00 → ₹645.16 applied to the first month and remaining ₹354.84 carried into the next month.
- If the student cancels after token verification, the bed becomes available again, but the token is not refunded.

SPARK COMPATIBILITY / BILL GENERATION

There is no scheduled backend on Spark. When the owner opens Rent Management, the app lazily creates any missing monthly rent records for confirmed bookings and reconciles move-out/extension changes. Students see the bills after the owner has generated them. The owner can also press “Generate missing rent records” to run reconciliation again.

OVERPAYMENT / FINAL SETTLEMENT

If a move-out recalculation makes verified payments exceed the final rent, the ledger displays the excess as a credit/overpayment for manual settlement by the owner. The app does not send a refund automatically.

TOKEN PAYMENT DISCLOSURE IN THE EXISTING PHASE 4 SCREEN

Before students submit the booking-token UTR, the existing Phase 4 token-payment card should show this notice immediately above the submission action:

"The booking token is non-refundable. Once verified, it will be adjusted against your first month's rent. If your first-month prorated rent is lower than the token, the unused amount carries forward to the next month during your stay. If you cancel after paying the token, the bed will be released but the token will not be refunded."

The Phase 4 StudentBookingsScreen.kt is intentionally not replaced by this package because the tested local Phase 4 file may contain newer uncommitted changes. The rent screen also repeats the policy after confirmation.

IMPORTANT

Apply the files only after preserving any local uncommitted changes. This package was assembled from the repository's master-branch sources available during this task. No GitHub files were changed.