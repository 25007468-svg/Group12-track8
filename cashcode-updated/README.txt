CASHCODE - student expense tracker (web + Java backend)
=======================================================

FOLDER LAYOUT
-------------
backend/    Java classes - ALL logic, calculations, validation, storage
frontend/   login.html (login/signup/OTP page), index.html (dashboard),
            auth.js + app.js, styles.css - what the browser shows
data/       created at runtime: users.txt, expenses.txt, ai_log.txt
data/reports/  generated reports saved as files (CSV export lands here)
reports/    (not used by the console draft - see above)
config.txt  AI settings (API_URL, API_KEY, MODEL) - copy config.example.txt
smtp-config.txt  (optional) gmail@gmail.com|app-password for real OTP emails

HOW TO RUN
----------
1. From this (CashCode) folder:
      javac -encoding UTF-8 backend/*.java
      java -cp backend CashCodeServer
2. Open http://localhost:8080 - you land on the login page
   ("Welcome to CashCode!").
3. First run creates an admin account: admin@cashcode.app / admin123
4. New student accounts start with RM 0 income and no transactions. Set monthly
   income on the Dashboard, then add expenses. The separate demo login still
   has sample transactions.

SHARED COPY
-----------
This package has empty users.txt, expenses.txt and ai_log.txt files in data/.
It excludes local user records, expenses, logs, config.txt and smtp-config.txt.
Without SMTP configuration, the signup
OTP is shown in the server console and returned in development mode. AI advice
uses fallback guidance until config.txt is supplied.
On macOS, use Terminal to run the two commands above; start-cashcode.bat is
for Windows only.

FRONTEND vs BACKEND
-------------------
- frontend/app.js only RENDERS what the backend returns and sends the
  user's actions back. No calculation happens in the browser.
- backend/CashCodeServer routes; SummaryService does every calculation
  (totals, categories, 50/30/20, daily/weekly series, flags, biggest
  expense); ExpenseManager validates and stores expenses; AuthService
  handles accounts and OTP; EmailService sends the OTP emails;
  AIHelper does the AI call and AIServiceException is its fallback.

TEXT FILE FORMATS (data folder, reloaded on restart)
----------------------------------------------------
users.txt   USER|email|passwordHash|salt|verified|ROLE|income|currency|goal|month|createdAt
            OTP|email|code|expiresAtMillis|used
            SESSION|token|email|expiresAtMillis
expenses.txt  id|userEmail|description|category|date|method|amount|flagged
ai_log.txt    timestamp | email | PROMPT: ... | REPLY: ...

API ENDPOINTS (all JSON; X-Auth-Token header for logged-in calls)
------------------------------------------------------------------
POST /api/register      {email, password}
POST /api/login         {email, password}          -> sends OTP
POST /api/verify-otp    {email, code}              -> {token}
POST /api/resend-otp    {email}
GET  /api/me | POST /api/logout
GET  /api/summary       -> every number for the dashboard
POST /api/transactions  {name, category, date, method, amount}
PUT/DELETE /api/transactions/{id}
POST /api/plan          {income, month, goal, currency}
POST /api/export        {month}                    -> CSV (also saved to data/reports/)
POST /api/ai-advice     {month}                    -> AI tips (ai_log.txt written)
ADMIN ONLY (Administrator role, checked server-side):
GET  /api/admin/users       -> every registered user
GET  /api/admin/expenses    -> every expense of every user
GET  /api/admin/ai-log      -> the AI log
POST /api/admin/delete-user {email}                -> removes user + their expenses

COURSE COMPLIANCE NOTES (strict no-java.util rule)
---------------------------------------------------
- All stored application objects live in PLAIN JAVA ARRAYS with a
  separate int counter: Storage holds users (User[] + userCount),
  transactions (Transaction[] + txCount), OTP codes and sessions
  (String[][] + counters). Searching, adding, deleting and sorting
  use hand-written loops (see Storage.removeAt/txsOf and
  SummaryService.sortTxByDateDesc - a hand-coded insertion sort).
- Category totals use a plain double[] indexed like Category.NAMES;
  exchange rates use parallel String[]/double[] arrays.
- NO java.util collection class (ArrayList, HashMap, List, Map, Set...)
  is used anywhere in the backend - not even for building replies.
  JSON request bodies are parsed into JsonObj, replies are assembled
  with JsonObj/JsonArr: two tiny classes that are themselves plain
  arrays (String[]/Object[]) with an int counter, so the same rule
  holds in the view layer too.
- Inheritance + polymorphism: abstract class User with Student and
  Administrator subclasses that override getRole() and describe().
- Custom exceptions, thrown and caught: ApiError (HTTP error answers),
  ValidationException (CHECKED - ExpenseManager.validate throws it for
  every invalid input and CashCodeServer catches it and shows a clean
  400 message) and AIServiceException (the AI fallback).
- File I/O: every restart reloads users.txt, expenses.txt and ai_log.txt;
  generated CSV reports are saved to data/reports/ as well.
- The demo launcher start-cashcode.bat starts ONE server. If the page
  ever stops responding, check Task Manager for stray java processes.
POST /api/plan          {income, month, goal, currency}
POST /api/reset-demo | /api/clear-all
POST /api/export        {month}                    -> {csv, fileName}
POST /api/ai-advice     {month}                    -> AI reply or fallback

OTP / DEV MODE
--------------
Without smtp-config.txt the OTP is printed on the server console AND
returned as devCode in the API response so the demo works end to end.
With smtp-config.txt present, real emails are sent via Gmail SMTP and
no devCode is returned.

AI INTEGRATION
--------------
- Every AI request goes through AIHelper.ask(String).
- The key lives in config.txt, not in source code.
- If the key or internet is missing, the endpoint returns rule-based
  fallback advice (source: "fallback") and the app keeps working.
- Every reply shown to a user is written to data/ai_log.txt.
