# Notification Spy

[Available on Google Play](https://play.google.com/store/apps/details?id=com.darkapps.notificationspy) · [Privacy policy](https://d-ark.github.io/notification-spy/privacy-policy.html)

An Android app that forwards push notifications to a webhook URL, turning your phone into an automation trigger.

## What it does

When a notification arrives from any app you choose, Notification Spy captures it and HTTP POSTs a JSON payload to a webhook endpoint you configure. You control which apps are monitored and where events are sent — no data ever goes to a third-party server.

Typical uses:
- Trigger a backend workflow when a banking app notifies you of a transaction
- Bridge phone events into tools like n8n, Make, Zapier, or a custom server
- Log notifications to a database for auditing or analytics

## Key principles

**User-controlled.** You explicitly select which apps' notifications are forwarded. Nothing is captured automatically.

**Your endpoint, your data.** Payloads go to a URL you provide. The app has no backend of its own and retains no data beyond local delivery history.

**Reliable delivery.** Failed webhook calls are retried with exponential backoff (up to 5 attempts) using WorkManager, so events survive network outages.

**Simple setup.** Enter a webhook URL or scan a QR code. A deep-link scheme (`notificationspy://webhook?url=...`) lets external tools configure the app in one tap.

## Webhook payload

```json
{
  "eventId": "uuid",
  "pkgName": "com.example.app",
  "title": "Notification title",
  "text": "Notification body",
  "timestamp": 1700000000000,
  "details": { "...": "raw Android extras" }
}
```

## Server setup

Notification Spy needs an endpoint of your own to send notifications to. It must:

- be reachable from your phone over `https://`
- accept `POST` requests with a `Content-Type: application/json` body (see [Webhook payload](#webhook-payload))
- respond with a `2xx` status within 10 seconds; anything else counts as a failed attempt and is retried, up to 5 attempts in total

A retried request carries the same `eventId`, so use it to ignore duplicates.

The webhook URL is the only credential the app sends, so include a long random token in it and have your server reject requests without it.

### Optional: QR code

To let users connect to your endpoint quickly, you can generate a QR code for the app to read. Encode either the webhook URL itself:

```
https://your-endpoint.example.com/hook
```

or the deep-link form, which also opens the app when scanned with the phone's camera:

```
notificationspy://webhook?url=https://your-endpoint.example.com/hook
```

If the webhook URL has its own query parameters, URL-encode it before putting it into the deep link. The app asks the user to confirm the URL before saving it.

## Tech stack

- **Kotlin + Jetpack Compose** — UI
- **NotificationListenerService** — notification access
- **WorkManager** — reliable background delivery with retry
- **Room** — local event history
- **DataStore** — settings persistence (webhook URL, allowed packages)

## Permissions

- `BIND_NOTIFICATION_LISTENER_SERVICE` — required to read notifications; granted explicitly by the user in system settings
- `INTERNET` — to POST payloads to the webhook

## Free and open source

Notification Spy is a non-commercial project: it's free to use, with no ads or paid features. You're welcome to fork and modify it under the [MIT License](LICENSE).

The only version I'm responsible for is the one I distribute through [Google Play](https://play.google.com/store/apps/details?id=com.darkapps.notificationspy), built from the code in [this repository](https://github.com/d-ark/notification-spy). This doesn't extend the warranty or liability terms of the license.

Forks and modified versions are independent of this project. I don't control or endorse them, and I'm not responsible for how they behave or what they're used for. If you publish one, please use your own name and icon so users don't mistake it for the original.

Only use the app on devices you own or are authorised to manage, and respect the privacy of people whose messages appear in your notifications.
