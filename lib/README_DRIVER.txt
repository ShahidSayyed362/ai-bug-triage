========================================================================
MySQL JDBC Driver Setup Instructions (mysql-connector-j)
========================================================================

This project uses pure Core Java (JDK 17+) and JDBC without Maven or Gradle.
You must manually place the MySQL Connector/J JAR file in this `lib/` folder.

1. Download the MySQL Connector/J driver (Platform Independent ZIP or JAR):
   - Official MySQL Downloads:
     https://dev.mysql.com/downloads/connector/j/
     (Select "Platform Independent" as the Operating System and download the ZIP/TAR archive,
      then extract the `mysql-connector-j-X.X.X.jar` file.)
   - Or directly from Maven Central:
     https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/8.4.0/mysql-connector-j-8.4.0.jar
     (or any 8.x / 9.x version)

2. Copy the downloaded JAR file into this directory:
   ai-bug-triage/lib/mysql-connector-j-X.X.X.jar

3. Verify the file is in place before compiling and running the server:
   - Windows (PowerShell / CMD):
     javac -d out src\*.java
     java -cp "out;lib\mysql-connector-j-X.X.X.jar" Main
   - macOS / Linux:
     javac -d out src/*.java
     java -cp "out:lib/mysql-connector-j-X.X.X.jar" Main

