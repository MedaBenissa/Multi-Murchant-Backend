# ERPNext OAuth connector

The platform connects to ERPNext using OAuth 2 Authorization Code with PKCE. Merchant passwords and ERPNext API keys are never collected.

## Required platform configuration

- `ERP_INTEGRATION_MASTER_KEY`: a Base64-encoded 32-byte random key used only to encrypt OAuth state and tokens at rest.
- `ERPNEXT_OAUTH_CLIENT_ID`: the public OAuth client ID registered by the platform ERPNext connector.
- `ERPNEXT_OAUTH_REDIRECT_URI`: the exact frontend callback URL registered in ERPNext.

Generate the encryption key outside source control and store it in the deployment secret manager. Never rotate it without a token re-encryption procedure.

## ERPNext registration

Each independent ERPNext site must know the platform OAuth client ID and redirect URI. The production onboarding path will use a small ERPNext companion app that registers the public PKCE client. Until that companion app exists, a System Manager can create an OAuth Client manually with:

- Grant type: Authorization Code
- Response type: Code
- Redirect URI: the configured `ERPNEXT_OAUTH_REDIRECT_URI`
- Scopes: `openid all`
- Client ID: the configured `ERPNEXT_OAUTH_CLIENT_ID`

The merchant then connects by entering their ERPNext site URL and signing in directly on that ERPNext site.

## Security defaults

- ERPNext sites must use HTTPS.
- Loopback, link-local and private IP destinations are rejected to reduce SSRF exposure.
- OAuth states expire after ten minutes and are single-use.
- PKCE uses `S256`.
- Tokens are encrypted with AES-256-GCM and merchant-specific associated data.
- HTTP redirects are not followed and response sizes are capped.
- Only merchant owners and administrators can manage the connection.
