# Dokumentacja wdrożenia projektu CHRONO na Dockerze

Dokument opisuje architekturę kontenerową, wymagania wstępne, konfigurację zmiennych środowiskowych, budowanie i uruchamianie środowiska, seedowanie bazy danych, zarządzanie wolumenami oraz uruchamianie testów wydajnościowych K6 dla systemu **CHRONO**.

---

## 1. Architektura środowiska Docker

Środowisko składa się z usług zdefiniowanych w pliku `docker-compose.yml`:
- **`postgres` (`chrono-postgres`)** – baza danych PostgreSQL 17 (`postgres:17-alpine`) z trwałym wolumenem `postgres_data` oraz automatycznym sprawdzaniem gotowości (`healthcheck` przez `pg_isready`).
- **`backend` (`chrono-backend`)** – aplikacja Spring Boot 4 / Java 25 działająca na porcie `8443` (HTTPS). Kontener czeka na status `service_healthy` bazy danych i przy starcie wykonuje migracje schematu Liquibase (`classpath:db/changelog/db.changelog-master.yaml`).
- **`frontend` (`chrono-gui`)** – aplikacja React serwowana przez Nginx na porcie `3000` (mapowanym na port `80` kontenera), przekierowująca żądania `/api/` (`proxy_pass`) do `https://backend:8443/api/`.
- **`k6` (`chrono-k6`)** – kontener `grafana/k6:latest` uruchamiany w profilu `perf` na czas testów obciążeniowych.

---

## 2. Wymagania wstępne

- **Docker Engine** oraz **Docker Compose** zainstalowane na systemie lokalnym.
- **Git** (na systemie Windows zalecany terminal **Git Bash** lub **WSL2**).
- Wolne porty na hoście:
    - `3000` – Frontend (HTTP)
    - `8443` – Backend (HTTPS)
    - `5432` – PostgreSQL (możliwość zmiany przez `POSTGRES_PORT` w pliku `.env`)

---

## 3. Konfiguracja zmiennych środowiskowych (`.env`) i certyfikatu HTTPS

Sekrety oraz certyfikaty nie są przechowywane w repozytorium Git ani kopiowane do obrazu Docker (pliki `.env`, `application-local.properties` oraz `*.p12` są wykluczone w `.gitignore` i `.dockerignore`).

### Krok 1: Utworzenie pliku `.env`
W głównym katalogu repozytorium utwórz plik `.env` na podstawie szablonu `.env.example`:

```bash
cp .env.example .env
```

Zestawienie zmiennych konfiguracyjnych w pliku `.env`:

| Zmienna | Opis | Domyślna / Przykładowa wartość |
| :--- | :--- | :--- |
| `POSTGRES_DB` | Nazwa bazy danych PostgreSQL | `chrono` |
| `POSTGRES_USER` | Użytkownik bazy danych PostgreSQL | `postgres` |
| `POSTGRES_PASSWORD` | Hasło użytkownika bazy danych (wymagane) | `change_me_postgres_password` |
| `POSTGRES_PORT` | Port bazy danych wystawiony na hoście | `5432` |
| `SPRING_PROFILES_ACTIVE` | Aktywny profil Spring Boot w kontenerze | `docker` |
| `APPLICATION_SECURITY_JWT_SECRET_KEY` | Klucz do podpisywania tokenów JWT | min. 32 znaki / Base64 |
| `APPLICATION_SECURITY_JWT_EXPIRATION` | Czas ważności tokenu JWT (ms) | `86400000` |
| `SPRING_MAIL_HOST` | Host serwera SMTP | `smtp.gmail.com` |
| `SPRING_MAIL_PORT` | Port serwera SMTP | `587` |
| `SPRING_MAIL_USERNAME` | Login / e-mail konta SMTP | `your_email@gmail.com` |
| `SPRING_MAIL_PASSWORD` | Hasło aplikacyjne SMTP | `change_me_mail_app_password` |
| `SSL_KEYSTORE_PATH` | Ścieżka na hoście do pliku keystore `.p12` | `./workforce-api/src/main/resources/chrono-keystore.p12` |
| `SERVER_SSL_KEY_STORE_PASSWORD` | Hasło do magazynu kluczy PKCS12 | `change_me_keystore_password` |
| `SERVER_SSL_KEY_STORE_TYPE` | Typ magazynu kluczy SSL | `pkcs12` |
| `SERVER_SSL_KEY_ALIAS` | Alias klucza SSL w magazynie | `chrono` |
| `CHRONO_GOOGLE_CLIENT_ID` | Identyfikator klienta Google OAuth2 | `your_google_client_id` |
| `CHRONO_GOOGLE_CLIENT_SECRET` | Sekret klienta Google OAuth2 | `GOCSPX-...` |
| `CHRONO_GOOGLE_TOKEN_ENCRYPTION_KEY` | Klucz szyfrowania tokenów Google | klucz 32-bajtowy |

### Krok 2: Magazyn kluczy HTTPS (`chrono-keystore.p12`)
Plik certyfikatu jest montowany do kontenera `chrono-backend` jako wolumen tylko do odczytu (`/app/certs/chrono-keystore.p12:ro`). Jeśli plik nie istnieje na dysku lokalnym, wygeneruj go narzędziem `keytool`:

```bash
keytool -genkeypair -alias chrono -keyalg RSA -keysize 2048 -storetype PKCS12 \
  -keystore workforce-api/src/main/resources/chrono-keystore.p12 -validity 3650 \
  -storepass TwojSekret -dname "CN=localhost, OU=Chrono, O=Chrono, L=Warsaw, S=MZ, C=PL"
```

Hasło podane w parametrze `-storepass` musi być identyczne z wartością zmiennej `SERVER_SSL_KEY_STORE_PASSWORD` w pliku `.env`.

---

## 4. Uruchomienie środowiska

Zbudowanie obrazów i uruchomienie kontenerów w tle:

```bash
docker compose up -d --build
```

Po zakończeniu migracji Liquibase i inicjalizacji danych początkowych (`DataInitializer`) aplikacja jest dostępna pod adresami:
- **Frontend (GUI):** `http://localhost:3000`
- **Backend (API):** `https://localhost:8443`

Domyślne konta tworzone na czystej bazie danych przez `DataInitializer`:
- `admin@chrono.pl` / `admin123` (`ROLE_ADMIN`)
- `hr@chrono.pl` / `hr123` (`ROLE_HR`)
- `kierownik@chrono.pl` / `manager123` (`ROLE_MANAGER`)
- `pracownik@chrono.pl` / `user123` (`ROLE_EMPLOYEE`)

---

## 5. Seedowanie bazy danych (200 użytkowników testowych)

Skrypt `performance-tests/seed.sql` tworzy w bazie 200 aktywnych użytkowników (`testuser1@chrono.pl` .. `testuser200@chrono.pl` z hasłem `password123`, `is_active = true`, `force_password_change = false`), przypisuje hierarchię (20 menedżerów `ROLE_MANAGER` × 9 podwładnych `ROLE_EMPLOYEE`) oraz politykę czasu pracy `Standard 8h`.

Ponieważ tabele są tworzone przez Liquibase podczas startu backendu, skrypt należy wykonać **po** pełnym uruchomieniu kontenera `chrono-backend`:

**Bash / Git Bash / Linux / macOS:**
```bash
docker compose exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < performance-tests/seed.sql
```

**Windows PowerShell:**
```powershell
Get-Content performance-tests/seed.sql | docker compose exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

---

## 6. Logi, zatrzymanie i reset wolumenów

### Sprawdzenie statusu i logów kontenerów
```bash
docker compose ps
docker compose logs -f
docker compose logs -f backend
docker compose logs -f postgres
```

### Zatrzymanie środowiska (z zachowaniem danych w wolumenie)
```bash
docker compose down
```

### Całkowity reset środowiska (usunięcie wolumenu `postgres_data`)
Komenda usuwa kontenery wraz z wolumenem bazy danych (przydatne np. w celu oczyszczenia bazy po testach wydajnościowych K6):
```bash
docker compose down -v
docker compose up -d
```

---

## 7. Uruchomienie testów wydajnościowych K6

Pełny przebieg testowy (wgranie `seed.sql`, zbiór statystyk `docker stats`, wykonanie scenariuszy `01-login-burst`, `02-employee-day`, `03-applications`, `04-manager-flow`, `05-reports` oraz wygenerowanie tabeli wyników Markdown) uruchamiany jest jedną komendą w **Git Bash / Linux / macOS**:

```bash
chmod +x performance-tests/run-all.sh
./performance-tests/run-all.sh baseline
```

Pliki wynikowe JSON, metryki `docker-stats.csv` oraz raport końcowy zapisywane są w katalogu:
`performance-tests/results/baseline/summary.md`

---

## 8. Rozwiązywanie problemów (Troubleshooting)

1. **Zajęty port `5432` na hoście (`Bind for 0.0.0.0:5432 failed: port is already allocated`):**
   W systemie działa lokalna instancja PostgreSQL. Zmień w pliku `.env` wartość `POSTGRES_PORT=5433` i uruchom ponownie `docker compose up -d`. Wewnątrz sieci Dockerowej backend nadal łączy się z bazą pod adresem `postgres:5432`.
2. **Błąd startu `chrono-backend` związany z certyfikatem SSL (`Keystore was tampered with, or password was incorrect` lub `FileNotFoundException`):**
   Upewnij się, że plik wskazany przez `SSL_KEYSTORE_PATH` istnieje na hoście oraz że hasło `SERVER_SSL_KEY_STORE_PASSWORD` w `.env` zgadza się z hasłem użytym przy generowaniu pliku `.p12`.
3. **Ostrzeżenie o certyfikacie SSL przy bezpośrednim wejściu na `https://localhost:8443`:**
   Backend korzysta z certyfikatu self-signed. Komunikacja przez frontend (`http://localhost:3000`) odbywa się przez reverse proxy Nginx z opcją `proxy_ssl_verify off;`, natomiast przy bezpośrednim wywołaniu portu `8443` w przeglądarce należy zaakceptować wyjątek bezpieczeństwa.
4. **Konwersja ścieżek w Git Bash na Windowsie oraz brak lokalnego Pythona 3:**
   Skrypt `performance-tests/run-all.sh` automatycznie ustawia `MSYS_NO_PATHCONV=1`, używa ścieżek względnych dla kontenera K6 i w razie braku lokalnego Pythona 3 generuje raport przy użyciu obrazu `python:3.11-slim`.
