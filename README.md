# Nobitex NAV Telegram Bot

![Java 21](https://img.shields.io/badge/Java-21-007396)
![Spring Boot 3](https://img.shields.io/badge/Spring%20Boot-3.3-6DB33F)
![Telegram Bot](https://img.shields.io/badge/Telegram-Bot-26A5E4)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A Spring Boot Telegram bot for small fund operations: investors can view their
share and estimated value or request a cancellation, while managers maintain
the roster and reconcile requests through Telegram.

The project combines Telegram command handling, an Excel-backed member
registry, and the Nobitex API to turn a manual investor-support workflow into
a compact operational tool.

## Main workflows

- Investors link their Telegram identity to a roster entry.
- Investors query their registered share and estimated portfolio value.
- Investors submit subscription-cancellation requests.
- Managers review and confirm cancellation requests.
- Managers upload an Excel member roster directly through Telegram.
- Managers view the Nobitex-backed wallet NAV and manage members or bans.
- Administrative actions are recorded in a local action log.

## Architecture

```mermaid
flowchart LR
    I["Investor"] --> T["Telegram Bot"]
    M["Manager"] --> T
    T --> B["Bot command layer"]
    B --> S["NAV and member services"]
    S --> E[("Excel member registry")]
    S --> N["Nobitex API client"]
    N --> API["Nobitex API"]
    S --> F[("Local manager state and logs")]
```

## Technology

- Java 21 and Spring Boot 3.3
- TelegramBots long-polling client
- Spring Cloud OpenFeign
- Apache POI for Excel files
- Lombok
- Local file-based runtime state

## Configuration

| Variable | Required | Purpose |
|---|---:|---|
| `TELEGRAM_BOT_TOKEN` | Yes | Token issued by BotFather |
| `TELEGRAM_MANAGER_IDS` | Yes | Comma-separated Telegram chat IDs allowed to run manager commands |
| `TELEGRAM_MANAGER_ID` | Alternative | Single manager ID when only one manager is required |

Default application properties:

```yaml
nobitex:
  base-url: https://apiv2.nobitex.ir
  currency: usdt
```

The configured currency is used against Rial (`rls`) when estimating the
wallet value.

## Run locally

### Prerequisites

- JDK 21
- Maven 3.9+
- A Telegram bot token
- At least one manager chat ID
- A Nobitex API token for wallet operations

```bash
git clone https://github.com/nima-mokhtarian/nobitex-nav-bot.git
cd nobitex-nav-bot

export TELEGRAM_BOT_TOKEN="your-bot-token"
export TELEGRAM_MANAGER_IDS="123456789"

mvn spring-boot:run
```

> This project targets JDK 21. Build it with JDK 21 rather than a newer,
> non-LTS JDK because annotation-processing compatibility varies by JDK and
> Lombok version.

## Commands

### Investor commands

| Command | Purpose |
|---|---|
| `/start` | Show the welcome message |
| `/help` | Show available commands |
| `/my_share` | Show the linked member's share and estimated value |
| `/cancel` | Submit a cancellation request |

### Manager commands

| Command | Purpose |
|---|---|
| `/nav` | Retrieve the current estimated wallet NAV |
| `/members` | List the member roster |
| `/add_member <phone> <share> <name>` | Add or update a member |
| `/remove_member <phone>` | Mark a member as deleted |
| `/my_share <phone>` | Look up a member |
| `/set_api <token>` | Configure the Nobitex API token |
| `/cancel_requests` | List pending cancellation requests |
| `/confirm_cancel <phone>` | Confirm the latest request for a member |
| `/banned` | List banned users |
| `/unban <chatId>` | Remove one ban |
| `/unban_all` | Clear all bans |

Managers can also upload the member roster as an Excel document.

## Excel roster

The first worksheet must contain `PhoneNumber`. The reader also supports:

| Column | Required | Default |
|---|---:|---|
| `PhoneNumber` | Yes | - |
| `FullName` | No | Empty |
| `ShareValue` | No | `0` |
| `Active` | No | `true` |
| `TelegramId` | No | Populated when the member links Telegram |
| `Deleted` | No | `false` |

Headers are case-insensitive; extra spaces and symbols are ignored.

## Runtime data

The application creates local files under `data/`, including:

- `data/members.xlsx`
- `data/manager-settings.json`
- action and workflow state

The directory is ignored by Git and must be backed up separately if the bot is
used for real operations.

## Security considerations

- Restrict `TELEGRAM_MANAGER_IDS` to trusted accounts.
- Use a least-privilege Nobitex API token; do not enable withdrawals unless
  the workflow explicitly requires them.
- Protect the runtime filesystem because manager settings and operational data
  are stored locally.
- Rotate bot and exchange tokens if they are exposed in chat, logs, backups, or
  screenshots.
- Replace local token persistence with a secret manager before production use.
- Avoid TRACE/DEBUG Telegram logging in production because updates may contain
  personal or operational data.

## Project status

This repository is an early public prototype. It has no automated test suite
and uses local files instead of a transactional database or durable workflow
engine. Review failure recovery, concurrency, authorization, audit retention,
privacy, secret storage, and financial reconciliation before production use.

## Contributing

High-value contributions include JDK 21 build automation, tests for Excel
parsing and authorization, encrypted secret storage, persistent workflow
state, and integration tests around the Nobitex client.

## License

Licensed under the [MIT License](LICENSE).
