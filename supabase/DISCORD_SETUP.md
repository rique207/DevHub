# Discord OAuth setup

1. Create a Discord application in https://discord.com/developers/applications.
2. In OAuth2, register the redirect URI `https://wiezmxcpdjumccchkegi.supabase.co/functions/v1/link-discord`.
3. Set `DISCORD_CLIENT_ID` and `DISCORD_CLIENT_SECRET` in Supabase Edge Function Secrets. Never put the secret in the Android app or the repository.
4. Open DevHub Settings > Discord > Authorize Discord, approve the identify permission, and return to the app.

The deployed function authenticates the start request using the Supabase session and consumes a one-time state for the browser callback. Discord tokens are not stored. No bot or Discord sign-in provider is needed.