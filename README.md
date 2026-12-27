<div dir="rtl">

# SitakoRanks 🇮🇷

> موتور کامل رنک‌های انیمیشن‌دار، نیم‌تگ سه‌بعدی مجازی، چت، تب‌لیست، اسکوربورد، فروشگاه رنک و پرمیشن Vault برای Paper 1.20.1

**نسخه:** `1.0.0` · **پلتفرم:** `Paper 1.20+` · **جاوا:** `17+` · **فایل‌های سورس:** `45 اصلی / 8 تست`

---

## نحوه کارکرد پلاگین

جایگزین یکپارچه و فوق‌سریع برای LuckPerms، TAB و پلاگین‌های نیم‌تگ است. از گرادیانت‌های متحرک RGB، بج‌های تصویری ریسورس‌پک (`<font:...>`) بدون براکت اضافه، نیم‌تگ‌های پکتی ProtocolLib (بدون موجودیت اضافی روی سرور)، تب‌لیست و اسکوربورد هوشمند ۱۰ فریم بر ثانیه، رنک‌های موقت، رنک دوم (Suffix)، سکه (`/coins`) و فروشگاه رنک (`/store`) پشتیبانی می‌کند.

## ویژگی‌های کلیدی

- تأمین‌کننده کامل Vault Permission و Chat با ارث‌بری رنک‌ها و ادیتور منویی `/rank perm`.
- گرادیانت‌های انیمیشن‌دار + حذف خودکار براکت `[]` برای بج‌های گرافیکی `<font:...>`.
- نیم‌تگ مجازی ProtocolLib (صفر لگ، صفر پرش) + تب‌لیست و اسکوربورد هوشمند.
- رنک‌های زمان‌دار، رنک پسوندی (Suffix)، سیستم سکه، فروشگاه `/store` و پرک‌های VIP.

## دستورات (Commands)

| دستور | نحوه استفاده | توضیح |
| :--- | :--- | :--- |
| `/rank` | `/rank <set|reset|info|perms|perm|checkperm|list|reload>` | Manage player ranks, view rank info, and edit rank permissions live |
| `/sb` | `/sb toggle` | Toggle your sidebar scoreboard |
| `/pperm` | `/pperm <add|remove|clear|info|gui> [args]` | OP/Admin Per-Player Online & Offline Permission Manager |
| `/stafflist` | `/stafflist [gui]` | Roster and Manager for Online and Offline Staff |
| `/store` | `/store` | Open the official server rank store |
| `/coins` | `/coins <set|give|take|check|reset> <player> [amount]` | Manage player coins for the rank store (Online & Offline) |
| `/workbench` | `/workbench` | Open a virtual crafting table anywhere |
| `/enderchest` | `/enderchest` | Open your ender chest from anywhere |
| `/feed` | `/feed` | Restore your hunger bar |
| `/heal` | `/heal` | Restore full health and hunger |
| `/condense` | `/condense` | Automatically compact raw ingots and minerals into blocks |
| `/hat` | `/hat` | Wear the held item as a hat |
| `/near` | `/near` | Scan nearby players |

## دسترسی‌ها (Permissions)

| نود دسترسی | پیش‌فرض | توضیح |
| :--- | :---: | :--- |
| `sitakoranks.admin` | `op` | Full administration permissions for SitakoRanks |
| `sitakoranks.store.use` | `true` | Allows opening the /store rank GUI |
| `sitakoranks.coins.admin` | `op` | Allows checking and modifying player coin balances |
| `sitakoranks.perks.workbench` | `op` | — |
| `sitakoranks.perks.enderchest` | `op` | — |
| `sitakoranks.perks.feed` | `op` | — |
| `sitakoranks.perks.heal` | `op` | — |
| `sitakoranks.perks.condense` | `op` | — |
| `sitakoranks.perks.hat` | `op` | — |
| `sitakoranks.perks.near` | `op` | — |
| `sitakoranks.chat.color` | `op` | Allows using color and formatting codes in chat |
| `sitakoranks.sb.toggle` | `true` | Allows toggling sidebar scoreboard visibility |
| `sitakoranks.bypass` | `op` | Allows bypassing rank hierarchy protection and changing own rank |

## تنظیمات و پیش‌نیازها

- دیتابیس سبک و سریع **SQLite** (حالت WAL)
- اتصال به **Vault API**
- ادغام‌های اختیاری: `Vault`، `SitakoEssentials`، `PlaceholderAPI`، `SitakoStream`، `ProtocolLib`
- بخش‌های `config.yml`: `animation`، `economy`، `chat`، `nametag`، `scoreboard`، `tablist`، `messages`

## بیلد و نصب (Build & Install)

</div>

```bash
mvn clean package
```

<div dir="rtl">

1. فایل `.jar` ساخته‌شده را از پوشه `target/` به پوشه `plugins/` سرور خود منتقل کنید.
2. سرور را ری‌استارت کنید تا فایل‌های تنظیمات پیش‌فرض ساخته شوند.

---

ساخته‌شده با ❤️ توسط **saeed1234** 🇮🇷 — توسعه‌دهنده پلاگین‌های اختصاصی ماینکرفت (**TakoMC / Sitako**)

</div>
