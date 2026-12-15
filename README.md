# marketplace-auth

Сервис аутентификации и профиля пользователей маркетплейса скинов CS.

## Назначение

- Вход через Steam (OIDC-прокси `steam-auth-proxy`).
- Выдача JWT access-токена и refresh-токена (UUID в БД).
- Хранение минимального профиля пользователя: `id`, `steamId`, `role`.
- Создание кошелька новому пользователю через Feign-вызов в `marketplace-wallet` (best-effort).

## Стек

- Java 21, Spring Boot 4.1.1, Spring Cloud 2025.1.3
- Spring Security + OAuth2 Client, JJWT 0.12.6
- Spring Data JPA / Hibernate, MySQL 8.4
- OpenFeign (клиент к wallet), Eureka Client
- `com.adelok:marketplace-common:1.0.1`

## Эндпоинты

### `AuthController` (`/api/v1/auth`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/api/v1/auth/me` | JWT | Текущий пользователь |
| POST | `/api/v1/auth/refresh` | refresh cookie | Обновить access-токен |
| POST | `/api/v1/auth/logout` | cookie | Отозвать refresh-токен и удалить cookie |

### OAuth2 (Steam)

| Метод | Путь | Описание |
|---|---|---|
| GET | `/oauth2/authorization/steam` | Старт OAuth2-флоу |
| GET | `/login/oauth2/code/steam` | Callback от OIDC-прокси |
| GET | `/oauth-success` | Финализация входа, установка cookie, редирект на фронтенд |

Вход выполняется только через Steam — парольных эндпоинтов нет.

## Токены и cookie

- **Access-токен** — JWT с claims `sub` (steamId), `userId`, `roles`, `iat`, `exp`. Время жизни по умолчанию 7 дней (`JWT_ACCESS_EXPIRATION_MS`, 604800000).
- **Refresh-токен** — UUID в таблице `refresh_tokens`, срок жизни 7 дней (`JWT_REFRESH_EXPIRATION_MS`).
- Cookie `jwt` (access) и `refresh_token` — `httpOnly`, `SameSite=Lax`, `path=/`.

## Модель данных

- `users`: `id`, `steam_id` (unique), `role`, `created_at`, `updated_at`.
- `refresh_tokens`: `id`, `user_id`, `token` (unique), `created_at`, `expires_at`, `revoked`.

## Безопасность

`SecurityConfig`: stateless, CSRF отключён, OAuth2 login через `MultiSessionOAuth2AuthorizationRequestRepository` (до 10 параллельных флоу в сессии). `JwtAuthFilter` читает токен из `Authorization: Bearer` или cookie `jwt` и загружает пользователя по `steamId`. Публично доступны OAuth2-маршруты, `/oauth-success`, `/api/v1/auth/refresh` и `/api/v1/auth/logout`.

## Feign

`WalletClient` → `marketplace-wallet`: `POST /user` с заголовком `Authorization: Bearer <JWT>`. Ошибка логируется, регистрация не откатывается.

## Конфигурация

| Параметр | Значение |
|---|---|
| `server.port` | `8081` |
| БД | `${DB_NAME:auth_db}` на `${DB_HOST:localhost}:${DB_PORT:3306}` |
| `jwt.secret` | `${JWT_SECRET}` |
| OAuth2 provider | `authorization-uri` → `localhost:19000`, `token-uri`/`user-info-uri` → `steam-auth-proxy:19000` |
| Eureka | `${EUREKA_HOST:localhost}:${EUREKA_PORT:8761}` |

## Запуск

```bash
mvn spring-boot:run
```

В Docker (из `marketplace-infra`):

```bash
docker compose up --build auth
```
