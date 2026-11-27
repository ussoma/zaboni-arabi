# Дарсҳои забони арабӣ

Барнома барои гӯш кардани дарсҳои забони арабӣ бо тест дар охири ҳар дарс.

| Қисм | Ҷой | Вазифа |
|---|---|---|
| Сервер ва сайти админ | `server/` | Cloudflare Worker + D1 (база) + R2 (аудио). Админ дарс, аудио ва тестҳоро илова мекунад. |
| Барномаи Android | `android/` | Kotlin + Jetpack Compose + Media3. Дарсро як бор зеркашӣ карда, бе интернет нигоҳ медорад. Дарси навбатӣ баъди супоридани тест кушода мешавад. |

## Чӣ тавр сохта мешавад

GitHub Actions ҳамаашро худаш месозад:

- **Сохтани барномаи Android** — ҳар бор, ки `android/` тағйир меёбад. Натиҷа дар саҳифаи **Actions** → охирин run → **Artifacts**:
  - `barnoma-baroi-sanjish-apk` — барои насб дар телефон ва санҷиш;
  - `barnoma-google-play-aab` — барои бор кардан ба Google Play.
- **Насби сервер** — ҳар бор, ки `server/` тағйир меёбад (вақте калидҳои Cloudflare гузошта шаванд).

## Танзимот (Settings → Secrets and variables → Actions)

**Secrets**

| Ном | Чист |
|---|---|
| `CLOUDFLARE_API_TOKEN` | Калиди API аз Cloudflare |
| `CLOUDFLARE_ACCOUNT_ID` | ID-и аккаунти Cloudflare |
| `ADMIN_PASSWORD` | Пароли панели админ |
| `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` | Калиди имзо барои Google Play |
| `SIDELOAD_KEYSTORE_BASE64`, `SIDELOAD_PASSWORD` | Калиди имзои APK барои паҳн кардан тавассути Telegram (ҳатмӣ) |

**Variables**

| Ном | Мисол |
|---|---|
| `SERVER_URL` | `https://arabic-lessons.НОМ.workers.dev` |
| `APP_ID` | `tj.nom.arabi` (баъди нашр иваз намешавад) |
| `APP_NAME` | `Дарсҳои арабӣ` |
