# Running with authentication

Default API access is fail closed. Set distinct high-entropy KAVACH_ADMIN_TOKEN and KAVACH_VIEWER_TOKEN using your secret/environment manager before starting the server. Each configured token must have at least 32 characters and no whitespace. Enter the appropriate token in the login form; the server chooses the role. Missing credentials cannot read protected reports or perform writes. /api/health remains public for health checks.

For local demonstrations only, run `bash ./start.sh --demo-auth` on Linux/macOS or `.\start.ps1 -DemoAuth` in PowerShell. This explicitly enables the demo identity buttons and requires a loopback bind. Set KAVACH_DEMO_AUTH=true only for the same local purpose. Do not use demo mode through a remote tunnel or proxy.

For API clients use the Authorization: Bearer header. Do not put tokens in URLs or commit them to source/config files. Rotate tokens by updating the externally managed value and restarting. Use TLS at the trusted ingress for remote traffic. Shared role credentials are not per-user identity or Cognito integration; review those requirements before production deployment.
