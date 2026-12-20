# Ftracker

Local-first India/INR expense and credit-card tracker. The Android phone is the source of truth. There is no cloud backend, no account, and no ads.

[Download 1.1.0](https://github.com/vishal-kumar3/ftracker/releases/latest) · [Landing page](https://vishal-kumar3.github.io/ftracker/) · [Source](https://github.com/vishal-kumar3/ftracker) · [License](LICENSE)

![Ftracker Home showing December spend](docs/media/home-light.png)

Screenshots and the demo clip use synthetic merchants, amounts, and card digits (`HDFC ••••1234`). They are not a real ledger.

## Demo

A short walkthrough of Home, Inbox, Accounts, and Settings:

https://github.com/vishal-kumar3/ftracker/blob/main/docs/media/ftracker-demo.mp4

## Features

- Capture bank and UPI alerts from notifications. Ftracker does not read SMS.
- Review parsed spends in Inbox: swipe right to approve, left to discard.
- See this month’s spend, card dues, and recent rows on Home.
- Track credit cards and bank accounts, utilization, statement dues, and mark-paid locally.
- Keep refunds, cashback, repayments, and bill payments out of spend.
- Set category budgets and merchant rules on the phone.
- Open a laptop dashboard over Sync Mode on a trusted Wi-Fi network. The PIN stays in memory.
- Import card-statement PDFs in the browser. PDF bytes stay on the laptop.
- Export and merge-import a ledger CSV. Android auto-backup stays off.

## Screenshots

| Home | Inbox | Accounts | Settings |
| :---: | :---: | :---: | :---: |
| ![Home](docs/media/home-light.png) | ![Inbox](docs/media/inbox-light.png) | ![Accounts](docs/media/accounts-light.png) | ![Settings](docs/media/settings-light.png) |

| This month | Dark Home |
| :---: | :---: |
| ![This month list](docs/media/home-light-list.png) | ![Dark Home](docs/media/home-dark.png) |

## Install

Ftracker is sideloaded. It is not on Google Play.

1. Download `ftracker-1.1.0.apk` from [Releases](https://github.com/vishal-kumar3/ftracker/releases/latest).
2. Open the APK on an Android 8.0+ phone and allow install from that source if asked.
3. Play Protect may warn about an unknown developer. That is normal for a sideloaded app.
4. Open Ftracker, grant notification access, and leave battery optimization off if your phone pauses background apps.

Updating: install the new APK over the old one. Uninstalling wipes the local ledger, so export CSV first if you need a copy.

Verify the download:

```shell
apksigner verify --print-certs ftracker-1.1.0.apk
```

Signing certificate SHA-256:

```
c1:73:34:74:da:a4:61:64:df:db:0d:8b:61:0f:d5:68:c6:32:83:91:fd:bc:ae:18:f9:32:aa:25:3d:a8:73:07
```

Daily application id: `com.ftracker.mobile`. Debug builds install beside it as **Ftracker Dev** (`com.ftracker.mobile.debug`).

## How to use

1. **Turn on capture.** Settings → Notification access. Ftracker reads finance-like notifications and stores them on the phone.
2. **File spends.** Inbox shows parsed alerts as cards. Pick a category, then Approve. Unsupported alerts stay in compact view until you dismiss them.
3. **Check the month.** Home shows reviewed spend, dues, and this month’s rows. Add a cash spend with **Add a spend**.
4. **Watch cards.** Accounts lists cards, utilization, and the due timeline. Mark paid updates the local statement. It does not pay a bank.
5. **Optional laptop view.** Settings → Start Sync Mode, then open the phone URL in a browser on the same Wi-Fi and enter the 4-digit PIN. Stop Sync Mode when you are done.

Spend is reviewed debits, minus refunds and cashback, floored at ₹0. Card repayments and bill payments are not spend. Unreviewed Inbox rows and flagged possible duplicates stay out of the total.

## Privacy

- Ledger, alerts, and accounts stay on the phone.
- Notification listener only. No `READ_SMS`.
- Sync Mode is an attended LAN session. Plain HTTP, in-memory PIN, CORS only for the Vite dashboard on localhost.
- CSV export asks Masked or Full before writing. Masked is the default.
- Do not commit real statements, screenshots of a real ledger, or unredacted exports.

## Build from source

JDK 17, Android SDK 35, Node for the dashboard.

```shell
cd web && npm ci && npm run build
cd ../mobile && ./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Signed release builds need a local keystore. See [`mobile/docs/setup.md`](mobile/docs/setup.md).

More docs:

- [Mobile setup](mobile/docs/setup.md)
- [Inbox](mobile/docs/inbox.md)
- [Parser](mobile/docs/transaction_parser.md)
- [Sync Mode](mobile/docs/local_sync.md)
- [CSV](mobile/docs/csv_export.md)
- [Dashboard](web/README.md)

## Author

Vishal Kumar — full stack developer. [GitHub](https://github.com/vishal-kumar3) · [Site](https://vishal-kumar3.vercel.app)

## License

[MIT](LICENSE). Bundled fonts are SIL OFL: IBM Plex Sans and Instrument Serif.
