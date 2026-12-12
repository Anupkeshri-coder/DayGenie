# Day-Genie ✨
### Context-Aware Intelligent Task Planning Application
*Minor Project – II | Narula Institute of Technology | AY 2025-26*

---

## Project Structure

```
daygenie/
├── README.md
├── .gitignore
├── pom.xml
│
└── src/main/
    ├── java/com/daygenie/
    │   ├── DayGenieApplication.java          # Entry point
    │   │
    │   ├── config/
    │   │   ├── JwtUtil.java                  # JWT token helper
    │   │   ├── JwtAuthFilter.java            # JWT request filter
    │   │   └── SecurityConfig.java           # Spring Security + CORS config
    │   │
    │   ├── controller/
    │   │   ├── AuthController.java           # POST /api/auth/login|register
    │   │   └── TaskController.java           # CRUD + NLP + complete + refresh
    │   │
    │   ├── dto/
    │   │   └── Dtos.java                     # Request/Response DTOs
    │   │
    │   ├── engine/
    │   │   └── DecisionEngine.java           # Rule-based risk analysis
    │   │
    │   ├── model/
    │   │   ├── User.java                     # JPA entity
    │   │   ├── Task.java                     # JPA entity
    │   │   ├── Priority.java                 # HIGH, MEDIUM, LOW
    │   │   ├── TaskCategory.java             # STUDY, MEETING, TRAVEL, etc.
    │   │   ├── TaskStatus.java               # PENDING, COMPLETED, etc.
    │   │   ├── RiskLevel.java                # LOW, MEDIUM, HIGH, UNKNOWN
    │   │   ├── Notification.java             # JPA entity
    │   │   └── NotificationStatus.java       # PENDING, SENT, FAILED, etc.
    │   │
    │   ├── repository/
    │   │   ├── UserRepository.java
    │   │   ├── TaskRepository.java
    │   │   └── NotificationRepository.java
    │   │
    │   ├── scheduler/
    │   │   └── NotificationScheduler.java    # Scheduled job that triggers reminders
    │   │
    │   └── service/
    │       ├── NlpParserService.java         # Rule-based NLP parser
    │       ├── WeatherService.java           # Weather API integration
    │       ├── MapsService.java              # Maps/Distance API integration
    │       ├── TaskService.java              # Business logic
    │       ├── UserService.java              # Registration + UserDetails
    │       ├── EmailService.java             # Sends reminder emails via SMTP
    │       ├── NotificationDispatcher.java   # Routes due reminders to the right channel
    │       └── NotificationService.java      # Notification business logic
    │
    └── resources/
        ├── application.properties
        ├── application.properties.example    # Safe template for GitHub
        │
        └── static/
            ├── index.html                    # Login / Register page
            ├── dashboard.html                # Main application page
            │
            ├── css/
            │   └── style.css                 # Global styling
            │
            ├── js/
            │   ├── model.js                  # API calls & state
            │   ├── view.js                   # UI rendering
            │   └── controller.js             # Event handling
            │
            ├── images/
            │   └── favicon.png               # Browser tab icon  
            │
            └── fonts/
                └── Waterlily.ttf             # Custom Day-Genie font
```

---

## How to Run

### Prerequisites
- Java 17+
- Maven 3.8+

### Steps

```bash
# 1. Clone the repository
git clone https://github.com/sarfaraj0777/Day-Genie.git
cd Day-Genie/daygenie

# 2. Create your own application.properties file
#    This project does NOT ship a ready-to-use application.properties,
#    since it contains personal/secret values. You must create it yourself:
cp src/main/resources/application.properties.example src/main/resources/application.properties

# 3. Open src/main/resources/application.properties and fill in YOUR OWN values:
#    - Database:     spring.datasource.url / username / password
#    - JWT secret:   daygenie.jwt.secret
#    - Weather API:  openweather.api.key       ← openweathermap.org/api
#    - Maps API:     openrouteservice.api.key  ← api.openrouteservice.org/
#    - Email (SMTP): spring.mail.username / spring.mail.password
#                     (used for task reminder email notifications —
#                      use a Gmail App Password, never your real password)
#
#    Without this file (and your own values inside it), the application
#    will NOT start.

# 4. Build & run
mvn spring-boot:run

# 5. Open browser
#    App:        http://localhost:8080
#    PostgreSQL: YOUR_POSTGRESQL_URL  (JDBC: org.postgresql.Driver)
```

The schema is auto-managed by Hibernate on startup — no manual migrations needed.

> ⚠️ **Important:** `application.properties` is git-ignored on purpose since it holds personal credentials (DB password, JWT secret, API keys, email/SMTP credentials). Always copy `application.properties.example` to `application.properties` and fill it in with your own values before running the project.

---

## API Endpoints

| Method | URL | Auth | Description |
|--------|-----|------|-------------|
| POST | `/api/auth/register` | ✗ | Register new user |
| POST | `/api/auth/login` | ✗ | Login → returns JWT |
| GET  | `/api/tasks` | ✓ | All active tasks |
| GET  | `/api/tasks/today` | ✓ | Today's tasks |
| GET  | `/api/tasks/{id}` | ✓ | Single task |
| POST | `/api/tasks` | ✓ | Create structured task |
| **POST** | **`/api/tasks/nlp`** | ✓ | **Create task from natural language** |
| PUT  | `/api/tasks/{id}` | ✓ | Update task |
| PATCH | `/api/tasks/{id}/complete` | ✓ | Mark task as done |
| DELETE | `/api/tasks/{id}` | ✓ | Delete task |
| POST | `/api/tasks/{id}/refresh` | ✓ | Re-run weather/route/decision |

### NLP endpoint example
```json
POST /api/tasks/nlp
{ "rawInput": "Go to college on Sunday at 9 AM" }
```
Returns a fully enriched Task with weather, route and risk recommendations.

---

## Environment Configuration (application.properties)

For security reasons, the real `application.properties` file is **not** included in this repository. Instead, a safe template is provided at:

```
src/main/resources/application.properties.example
```

Before running the project, copy it and fill in your own personal values:

```bash
cp src/main/resources/application.properties.example src/main/resources/application.properties
```

Then edit `application.properties` and set:

```properties
# JWT
daygenie.jwt.secret=YOUR_JWT_SECRET

# Database
spring.datasource.url=DB_CONNECTION
spring.datasource.username=USERNAME
spring.datasource.password=PASSWORD

# Weather & Maps
openweather.api.key=YOUR_OPENWEATHER_KEY
openrouteservice.api.key=YOUR_OPENROUTESERVICE_API_KEY

# Email notifications (Gmail SMTP) — used for task reminder emails
spring.mail.host=smtp.gmail.com
spring.mail.port=587
spring.mail.username=${MAIL_USERNAME}
spring.mail.password=${MAIL_PASSWORD}
spring.mail.properties.mail.smtp.auth=true
spring.mail.properties.mail.smtp.starttls.enable=true
spring.mail.properties.mail.smtp.ssl.trust=smtp.gmail.com

# Minutes before a task's scheduled time that the reminder email is sent
daygenie.notification.reminder-minutes-before=30
```

**Notes on the email feature:**
- Use a **Gmail App Password** (Google Account → Security → App Passwords) — never your real Gmail password.
- It's recommended to set `MAIL_USERNAME` and `MAIL_PASSWORD` as environment variables rather than hardcoding them in the file.
- Never commit `application.properties` with real values filled in — it's already excluded via `.gitignore`.

---

## Database Setup (PostgreSQL)

1. Install PostgreSQL and create the database:
```sql
   CREATE DATABASE daygenie;
```
2. Update `application.properties` with your credentials:
```properties
   spring.datasource.url=jdbc:postgresql://localhost:5432/daygenie
   spring.datasource.username=your_username
   spring.datasource.password=your_password
```
---

## Technologies Used

| Layer | Technology                                          |
|-------|-----------------------------------------------------|
| Backend | Java 17, Spring Boot 3.2                            |
| Security | Spring Security + JWT (JJWT)                        |
| Database | Supabase postgreSQL via Spring Data JPA             |
| NLP | Rule-based regex and natty parser (no external lib) |
| Weather API | OpenWeatherMap `/forecast`                          |
| Maps API | Open Route Service                                  |
| Notifications | Spring Mail (Gmail SMTP) — scheduled task reminder emails |
| Frontend | HTML5, CSS3, Vanilla JS (MVC — 3 separate files)    |
| Build | Maven                                               |

---

## Team
| Name | Roll No. |
|------|----------|
| Sarfaraj Islam | 96 |
| Reetam Chakraborty | 95 |
| Anup Keshri | 74 |
| Aniket Raj | 77 |

Supervisor: **Anirban Bhar**, Assistant Professor, Dept. of IT, NIT