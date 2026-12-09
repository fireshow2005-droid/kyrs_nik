# МедЗапись — онлайн-запись к врачу

Курсовой проект: веб-приложение для записи к врачу с тремя ролями — клиент, врач и администратор.

- **Backend:** Java 17, встроенный `HttpServer`, собственный роутер, Jackson, JDBC, SQLite.
- **Frontend:** HTML5, CSS3, JavaScript (ES-модули), без npm и сборки.
- **Без Spring:** все зависимости собираются вручную в `App`, бизнес-логика и SQL разнесены по пакету `service`.
- **Кроссплатформенность:** есть `run.bat` для Windows и `run.sh` для Linux/macOS; проект также можно собрать вручную через Maven.

## Что реализовано

- регистрация, вход и выход для трёх ролей;
- BCrypt-хэширование паролей;
- серверные сессии с cookie `SESSION`;
- защита API и HTML-кабинетов по ролям;
- каталог врачей с поиском по специальности и фамилии;
- карточка врача: слоты, отзывы, дипломы и сертификаты;
- карусель документов и полноэкранный просмотр PNG/PDF;
- запись на приём, отмена, перенос и завершение;
- отзывы с модерацией и рейтингом;
- расписание врача и администратора;
- статистика клиники и врача;
- 8 таблиц SQLite, внешние ключи и индексы;
- 6 интеграционных тестов.

## Требования

На любом устройстве нужны только:

1. **JDK 17**;
2. **Maven 3.9+**;
3. свободный порт **8080**;
4. Git — чтобы клонировать репозиторий.

Проверка:

```bash
java -version
mvn -version
```

## Структура репозитория

```text
pom.xml
run.bat                  запуск для Windows
run.sh                   запуск для Linux/macOS
src/main/java/...        10 Java-классов backend
src/main/resources/
  schema.sql             8 таблиц SQLite
  static/                HTML, CSS, JS и runtime-ассеты
src/test/java/...        интеграционные тесты
openspec/                спецификации и архив изменений
README.md
```

В репозитории нет отчётов, диаграмм, скриншотов и других материалов для защиты — только код и файлы, необходимые для запуска приложения.

---

# Запуск по шагам

## Вариант 1. Windows

### Шаг 1. Установить JDK 17 и Maven

Если уже установлены — переходи к шагу 2.

Через `winget`:

```powershell
winget install EclipseAdoptium.Temurin.17.JDK
winget install Apache.Maven
```

Либо установить вручную:

- JDK 17: https://adoptium.net/temurin/releases/?version=17
- Maven: https://maven.apache.org/download.cgi

Проверка:

```powershell
java -version
mvn -version
```

### Шаг 2. Клонировать проект

```powershell
git clone https://github.com/fireshow2005-droid/kyrs_nik.git
cd kyrs_nik
```

### Шаг 3. Запустить

Двойным кликом по `run.bat` или из PowerShell:

```powershell
.\run.bat
```

Скрипт сам:

- создаст `.tmp` для SQLite;
- соберёт `target\doctor-appointment-1.0.0.jar`;
- запустит приложение на `http://localhost:8080`.

### Шаг 4. Открыть сайт

```text
http://localhost:8080
```

### Шаг 5. Остановить

`Ctrl+C` в окне терминала.

### Если `run.bat` не сработал — вручную

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.13.11-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

$env:TMP = "$PWD\.tmp"
$env:TEMP = $env:TMP
New-Item -ItemType Directory -Force $env:TMP | Out-Null
New-Item -ItemType Directory -Force "$env:TMP\sqlite" | Out-Null
$env:JAVA_TOOL_OPTIONS = "-Djava.io.tmpdir=$env:TMP -Dorg.sqlite.tmpdir=$env:TMP\sqlite"

mvn clean package
java -jar target\doctor-appointment-1.0.0.jar
```

---

## Вариант 2. Linux

### Шаг 1. Установить JDK 17 и Maven

Ubuntu / Debian:

```bash
sudo apt update
sudo apt install -y openjdk-17-jdk maven
```

Fedora:

```bash
sudo dnf install -y java-17-openjdk-devel maven
```

Arch Linux:

```bash
sudo pacman -S jdk17-openjdk maven
```

Проверка:

```bash
java -version
mvn -version
```

### Шаг 2. Клонировать проект

```bash
git clone https://github.com/fireshow2005-droid/kyrs_nik.git
cd kyrs_nik
```

### Шаг 3. Запустить

```bash
chmod +x run.sh
./run.sh
```

Если `chmod` недоступен:

```bash
bash run.sh
```

### Шаг 4. Открыть сайт

```text
http://localhost:8080
```

### Шаг 5. Остановить

`Ctrl+C`.

### Если `run.sh` не сработал — вручную

```bash
mvn clean package
java -jar target/doctor-appointment-1.0.0.jar
```

---

## Вариант 3. macOS

### Шаг 1. Установить JDK 17 и Maven

Через Homebrew:

```bash
brew install openjdk@17 maven
```

Подключить JDK:

```bash
export JAVA_HOME="$(brew --prefix openjdk@17)"
export PATH="$JAVA_HOME/bin:$PATH"
```

Проверка:

```bash
java -version
mvn -version
```

### Шаг 2. Клонировать проект

```bash
git clone https://github.com/fireshow2005-droid/kyrs_nik.git
cd kyrs_nik
```

### Шаг 3. Запустить

```bash
chmod +x run.sh
./run.sh
```

### Шаг 4. Открыть сайт

```text
http://localhost:8080
```

### Шаг 5. Остановить

`Ctrl+C`.

### Если `run.sh` не сработал — вручную

```bash
mvn clean package
java -jar target/doctor-appointment-1.0.0.jar
```

---

## Порт и база данных

По умолчанию:

- порт — `8080`;
- база — `data/app.db`.

### Другой порт

Windows PowerShell:

```powershell
$env:PORT = "8081"
java -jar target\doctor-appointment-1.0.0.jar
```

Linux / macOS:

```bash
PORT=8081 java -jar target/doctor-appointment-1.0.0.jar
```

### Другое расположение базы

Windows:

```powershell
$env:APP_DB = "$PWD\data\clinic.db"
java -jar target\doctor-appointment-1.0.0.jar
```

Linux / macOS:

```bash
APP_DB="$PWD/data/clinic.db" java -jar target/doctor-appointment-1.0.0.jar
```

## Сброс базы

Остановить приложение и удалить файл базы.

Windows:

```powershell
Remove-Item .\data\app.db -Force
```

Linux / macOS:

```bash
rm -f data/app.db
```

При следующем запуске база, схема и демо-данные создадутся заново.

## Демо-аккаунты

| Роль | Email | Пароль | Кабинет |
|---|---|---|---|
| Клиент | `client@clinic.ru` | `client123` | `/client.html` |
| Врач | `doctor@clinic.ru` | `doctor123` | `/doctor-dashboard.html` |
| Врач | `doctor2@clinic.ru` | `doctor123` | `/doctor-dashboard.html` |
| Врач | `smirnova@clinic.ru` | `doctor123` | `/doctor-dashboard.html` |
| Администратор | `admin@clinic.ru` | `admin123` | `/admin.html` |

## Проверка

Linux / macOS:

```bash
curl -I http://localhost:8080/
curl http://localhost:8080/api/public/doctors
```

Windows PowerShell:

```powershell
Invoke-WebRequest http://localhost:8080/ | Select-Object StatusCode
Invoke-WebRequest http://localhost:8080/api/public/doctors | Select-Object StatusCode
```

Ожидается `200 OK`.

## Тесты

```bash
mvn test
```

Тесты поднимают приложение на случайном порту с временной SQLite-базой и не изменяют `data/app.db`.

## API — кратко

| Метод | Путь | Доступ |
|---|---|---|
| POST | `/api/auth/register` | гость |
| POST | `/api/auth/login` | гость |
| POST | `/api/auth/logout` | авторизован |
| GET | `/api/auth/me` | авторизован |
| GET | `/api/public/specialties` | все |
| GET | `/api/public/doctors` | все |
| GET | `/api/public/doctors/{id}` | все |
| GET | `/api/public/doctors/{id}/slots` | все |
| GET | `/api/public/doctors/{id}/documents` | все |
| GET | `/api/public/doctors/{id}/reviews` | все |
| GET | `/api/client/appointments` | клиент |
| POST | `/api/client/appointments` | клиент |
| POST | `/api/client/appointments/{id}/cancel` | клиент |
| POST | `/api/client/appointments/{id}/reschedule` | клиент |
| GET | `/api/doctor/appointments` | врач |
| POST | `/api/doctor/appointments/{id}/complete` | врач |
| GET | `/api/doctor/schedule` | врач |
| POST | `/api/doctor/slots` | врач |
| GET | `/api/admin/appointments` | администратор |
| GET | `/api/admin/doctors` | администратор |
| GET | `/api/admin/reviews` | администратор |
| GET | `/api/admin/statistics` | администратор |

## Архитектура

```text
Браузер (HTML/CSS/JS)
        ↓ HTTP/JSON
JDK HttpServer
        ↓
Router + проверка роли
        ↓
Api
        ↓
service/* + SQL
        ↓
Db (JDBC)
        ↓
SQLite (data/app.db)
```

Основные классы:

| Класс | Назначение |
|---|---|
| `Main` | запуск |
| `App` | сборка зависимостей и HttpServer |
| `api/Api.java` | маршруты и роли |
| `service/*.java` | 6 бизнес-сервисов и общие helper-методы |
| `db/Db.java` | JDBC, schema.sql, транзакции |
| `session/Sessions.java` | сессии и cookie |
| `web/*.java` | Request, Response, Router, Handler, статика |
| `dto/*.java` | JSON-контракты: 23 отдельных record |
| `seed/Seeder.java` | демо-данные |
| `Role` | роли |
### Структура исходников

```text
src/main/java/ru/course/doctorapp/
├── Main.java
├── App.java
├── Role.java
├── api/
│   └── Api.java
├── service/
│   ├── AuthService.java
│   ├── DoctorService.java
│   ├── ScheduleService.java
│   ├── AppointmentService.java
│   ├── ReviewService.java
│   ├── StatisticsService.java
│   ├── ServiceSupport.java
│   └── внутренние row-модели
├── web/
│   ├── Request.java
│   ├── Response.java
│   ├── Router.java
│   ├── Route.java
│   ├── Match.java
│   ├── Handler.java
│   ├── ApiException.java
│   ├── Json.java
│   └── StaticFiles.java
├── db/
│   ├── Db.java
│   ├── RowMapper.java
│   └── Work.java
├── session/
│   └── Sessions.java
├── seed/
│   └── Seeder.java
└── dto/
    └── 23 DTO-файла
```


## Частые ошибки

### `java: command not found`

JDK не установлен или не добавлен в `PATH`. Установи JDK 17 и проверь:

```bash
java -version
```

### `mvn: command not found`

Maven не установлен или не добавлен в `PATH`. Проверь:

```bash
mvn -version
```

### `Address already in use`

Порт занят. Запусти на другом порту:

```bash
PORT=8081 java -jar target/doctor-appointment-1.0.0.jar
```

### `NativeLibraryNotFoundException`

SQLite-драйверу нужна доступная временная папка. Используй `run.sh` / `run.bat`, либо задай:

```bash
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$(pwd)/.tmp -Dorg.sqlite.tmpdir=$(pwd)/.tmp/sqlite"
```

Windows PowerShell:

```powershell
$env:JAVA_TOOL_OPTIONS = "-Djava.io.tmpdir=$PWD\.tmp -Dorg.sqlite.tmpdir=$PWD\.tmp\sqlite"
```

### `database is locked`

Уже запущен второй экземпляр приложения. Останови старый процесс и запусти один.

## Ограничения

- нет HTTPS и CSRF-токенов;
- нет подтверждения email и восстановления пароля;
- сессии хранятся в памяти;
- SQLite и одно соединение — для учебной нагрузки;
- нет rate limiting и полноценного аудита.

Проект учебный; для production нужны HTTPS, PostgreSQL, Redis для сессий, CSRF, резервное копирование и аудит.
