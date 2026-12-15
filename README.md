# marketplace-auth

Сервис аутентификации и профиля пользователей маркетплейса скинов CS.

## Назначение

- Вход через Steam (OpenID 2.0 через OIDC-прокси `steam-auth-proxy`).
- Выдача JWT access-токена и refresh-токена (UUID, хранится в БД).
- Хранение профиля пользователя (steamId, personaName, avatarUrl, tradeLink).
- Регистрация в Eureka и создание кошелька новому пользователю через Feign-вызов в `marketplace-wallet`.

## Стек

- Java 21, Spring Boot 4.1.1, Spring Cloud 2025.1.3
- Spring Security + OAuth2 Client, JJWT 0.12.6
- Spring Data JPA / Hibernate, MySQL 8.4
- OpenFeign (клиент к wallet), Eureka Client
- `com.adelok:marketplace-common:1.0.1`

## Эндпоинты

### `AuthController` (базовый путь `/api/v1/auth`)

| Метод | Путь | Авторизация | Описание |
|---|---|---|---|
| GET | `/api/v1/auth/me` | JWT | Получить текущего пользователя |
| PATCH | `/api/v1/auth/me` | JWT | Обновить trade link (валидация `@Pattern`) |
| POST | `/api/v1/auth/refresh` | JWT (см. замечание) | Обновить access-токен (refresh из cookie) |
| POST | `/api/v1/auth/logout` | JWT (см. замечание) | Отзыв refresh-токена + удаление cookie |

### OAuth2 (Steam)

| Метод | Путь | Описание |
|---|---|---|
| GET | `/oauth2/authorization/steam` | Старт OAuth2-флоу |
| GET | `/login/oauth2/code/steam` | Callback от OIDC-прокси |
| GET | `/oauth-success` | Финализация входа, выдача cookie, редирект на фронтенд |

> Эндпоинта `POST /api/v1/auth/login` **нет** (ранее ошибочно упоминался в README). Вход только через Steam.

## Токены

- **Access-токен** — JWT, claims: `sub` (steamId), `userId`, `roles` (`"ROLE_"+role`), `iat`, `exp`. Время жизни 15 минут (`JWT_ACCESS_EXPIRATION_MS`, default 900000).
- **Refresh-токен** — случайный UUID (не JWT), хранится в таблице `refresh_tokens`. Время жизни 7 дней (`JWT_REFRESH_EXPIRATION_MS`, default 604800000).

Cookie: `jwt` (access, 1 день), `refresh_token` (7 дней). Обе httpOnly, `SameSite=Lax`, `secure=false`.

## Модель данных

### users
- `id` (UUID PK), `steam_id` (unique), `email` (unique, nullable)
- `password_hash` (nullable), `role` (`USER`/`ADMIN`), `trade_link`
- `avatar_url`, `persona_name`, `status` (`ACTIVE`/`BLOCKED`)
- `created_at`, `updated_at`

### refresh_tokens
- `id` (UUID PK), `user_id` (FK), `token` (unique)
- `created_at`, `expires_at`, `revoked` (boolean)

## Бизнес-логика

### `AuthService`
- `loginOrRegisterBySteamId(steamId)` — найти или создать пользователя; при создании best-effort вызвать `walletClient.createWallet`; выдать access + refresh.
- `refresh(refreshToken)` — валидировать refresh, выдать новый access.
- `updateTradeLink(user, tradeLink)` — обновить профиль.
- `logout(refreshToken)` — отозвать refresh.

### `RefreshTokenService`
- `create(user)` — UUID-токен + срок жизни.
- `validate(token)` — проверить наличие, отзыв и срок.
- `revoke(token)` — отозвать.

## Безопасность

`SecurityConfig`: stateless, CSRF/отключены, OAuth2 login с `MultiSessionOAuth2AuthorizationRequestRepository` (до 10 параллельных флоу в сессии), `defaultSuccessUrl("/oauth-success")`. `JwtAuthFilter` читает токен из `Authorization: Bearer` или cookie `jwt`, загружает роли из БД через `CustomUserDetailsService`. Ролевые правила (`hasRole`) не используются — любой аутентифицированный имеет доступ.

## Feign

`WalletClient` → `marketplace-wallet`: `POST /user` с заголовком `Authorization: Bearer <JWT>` — создание кошелька при регистрации (кошелёк берёт `userId` из токена). Ошибка логируется, регистрация не откатывается.

## Конфигурация (`application.yaml`)

| Параметр | Значение |
|---|---|
| `server.port` | `8081` |
| БД | `${DB_NAME:auth_db}` на `${DB_HOST:localhost}:${DB_PORT:3306}` |
| `jwt.secret` | `${JWT_SECRET}` (без дефолта) |
| OAuth2 provider | `authorization-uri` → `localhost:19000`, `token-uri`/`user-info-uri` → `steam-auth-proxy:19000` |
| Eureka | `${EUREKA_HOST:localhost}:${EUREKA_PORT:8761}` |

## Запуск

Локально (нужны MySQL `auth_db` и OIDC-прокси на 19000):

```bash
mvn spring-boot:run
```

В Docker (из `marketplace-infra`):

```bash
docker compose up --build auth
```

## Известные проблемы и TODO

- **refresh/logout требуют JWT**: эти эндпоинты не в `permitAll`, поэтому после истечения access-токена обновить его нельзя (запрос отклонит `JwtAuthFilter` → 401). Дизайн-дефект.
- **Несогласованный хост Steam**: `authorization-uri` = `localhost:19000`, а `token-uri`/`user-info-uri` = `steam-auth-proxy:19000`.
- **Хардкод редиректа** на `http://localhost:5173/` в `OAuth2SuccessController`.
- **CORS без PATCH**: метод `PATCH /api/v1/auth/me` есть, а `PATCH` не в списке allowed methods.
- Мёртвый код: `LoginRequest`, `RefreshRequest`, `LogoutRequest`, `existsBySteamId`, `deleteByUser`, `revokeAllForUser`.
- Создание кошелька best-effort — пользователь может остаться без кошелька.
- `secure=false` у cookie (только для локальной разработки).
