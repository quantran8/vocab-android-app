# Premium and ads setup (Google Play)

The Android app sells Syll Premium only through Google Play Billing; the backend verifies every purchase and listens to Real-time Developer Notifications. Contract: `backend/docs/FRONTEND_FLOW.md` §16.4. iOS counterpart: `ios_app/docs/PREMIUM_SETUP.md` and `ADS_SETUP.md`.

## Play Console

1. **Payments profile** active (merchant account), or products never load.
2. **Subscriptions** (Monetize → Subscriptions), each with one auto-renewing base plan:
   - `syll.premium.yearly` (base plan 1 year); an optional free-trial offer on it
   - `syll.premium.halfyear` (base plan 6 months)
   - `syll.premium.monthly` (base plan 1 month)
   - `syll.premium.yearly.welcome` (base plan 1 year, same price as yearly): the limit offer (backend FRONTEND_FLOW §16.1). Give it one offer, eligibility "New customer acquisition", with a single phase "Single payment" for 1 year at the first-year price (Vietnam: 299.000 ₫ against 399.000 ₫). Never listed on the paywall: the app shows it for 48 hours once the free words run out, as `limitOffer` in `GET /me` says, and only while Play lists that offer for the account (otherwise the usual paywall).

   The ids must match `PremiumProduct` (`core/domain/premium`) and the backend's `PLAYSTORE_PRODUCT_IDS`: a plan Play sells that the backend doesn't know is answered `PLAYSTORE_PURCHASE_INVALID`, left unacknowledged and refunded. The paywall lists the server's `features.playStorePaywall` in that order (`PLAYSTORE_PAYWALL_PRODUCT_IDS`, default yearly, six months, monthly, lifetime; an older backend: `PremiumProduct.paywall`), leaving out any Play doesn't return. It sells a free-trial or first-year offer when Play lists one for the account, else the base plan.

   Prices are set per country in Play Console; the app shows only what Play returns. Launch prices for Vietnam, as on iOS: monthly 49.000 ₫, six months 249.000 ₫, yearly 399.000 ₫.

3. **One-time product** (Monetize → One-time products) `syll.premium.lifetime`: Premium for life, paid once (Vietnam: 1.490.000 ₫). The app never consumes it; it acknowledges it after the backend answers, like a subscription. The id must be in the backend's `PLAYSTORE_LIFETIME_PRODUCT_IDS` (`PremiumProduct.lifetimeIds` on the app). It is listed under "Or pay once", apart from the subscriptions.
4. **Real-time developer notifications** (Monetize → Monetization setup): a Pub/Sub topic with a **push** subscription to `https://<backend host>/v1/playstore/notifications`, authentication enabled (a service account; its audience → `PLAYSTORE_PUSH_AUDIENCE`, its email → `PLAYSTORE_PUSH_SERVICE_ACCOUNT`). "Send test notification" should answer 200. Turn on voided purchase notifications for the topic, so a refunded lifetime purchase ends Premium.
5. **API access:** a service account with "View financial data" and "Manage orders and subscriptions"; its JSON key → `PLAYSTORE_SERVICE_ACCOUNT_JSON`.
6. **License testing:** add tester accounts; test purchases renew every few minutes.

## App build

| Gradle property | Meaning |
| --- | --- |
| `-PadmobAppId=…` | AdMob app ID (manifest). Default: Google's **test** app ID |
| `-PadmobInterstitialUnitId=…` | Interstitial unit. Default: Google's **test** unit |
| `-PadmobRewardedUnitId=…` | Rewarded unit (Puzzle Challenge replay). Default: Google's **test** unit |
| `-PtermsUrl=…`, `-PprivacyPolicyUrl=…` | Terms of Use and Privacy Policy (paywall, sign-up consent, Settings). Default: `https://syll.me/terms.html`, `https://syll.me/privacy.html`; empty leaves the link out |

Replace the AdMob test IDs before release. In AdMob, create a GDPR message under Privacy & messaging (the app shows it through UMP before any ad request) and publish `app-ads.txt`. Play Console → App content: declare ads and the advertising ID (the SDK adds `AD_ID`).

## Backend

`REDEEM_ENABLED`, `AD_EVERY_SESSIONS` as on iOS, plus `PLAYSTORE_PACKAGE_NAME` (`com.syll`), `PLAYSTORE_PRODUCT_IDS` (`syll.premium.monthly,syll.premium.halfyear,syll.premium.yearly,syll.premium.yearly.welcome`), `PLAYSTORE_LIFETIME_PRODUCT_IDS` (`syll.premium.lifetime`), `PLAYSTORE_PAYWALL_PRODUCT_IDS`, `PLAYSTORE_SERVICE_ACCOUNT_JSON`, `PLAYSTORE_PUSH_AUDIENCE`, `PLAYSTORE_PUSH_SERVICE_ACCOUNT` (backend `DEPLOYMENT.md`).
