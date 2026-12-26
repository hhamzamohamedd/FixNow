# Login repair
The included H2 trace recorded missing SERVICE_REQUESTS.PAYMENT_STATUS on dashboard queries. The startup SQL adds missing payment columns without dropping tables. Existing requests receive UNPAID only when the column is newly created; existing payment values are preserved. The entity also declares a database default for Hibernate schema updates.

Stop all running FixNow instances, extract this archive into a new folder, open pom.xml in IntelliJ, reload Maven and run FixnowApplication with the project folder as working directory. On Windows you can alternatively run `mvnw.cmd clean spring-boot:run`. Open http://localhost:8080/login and use your existing account. The original database and backup databases are included. Do not run two instances against the same database file.

Runtime verification was unavailable in the repair environment (Maven/dependencies not installed). If an error persists, check the Spring Boot console for the first exception.
