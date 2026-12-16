# Dream Team | Library Management System

## Run on Windows
Extract the ZIP to a writable folder. Install JDK 17+ with java and javac on PATH and MySQL Server 8.0 in its default Program Files folder. Connector/J and its license are included. Double-click run.cmd or type .\run.cmd in PowerShell. Wait for first-time setup.

Create your admin account when prompted. Use letters, digits or underscores for usernames and at least eight characters for passwords. Password input may be hidden. Choose 1 to log in or 2 to register a student. Use 0 to log out and 0 again to exit cleanly.

## Three-minute review
1. Log in as admin. Show the catalog, add a one-copy book and note its ID. Log out.
2. Register two students. Log in as the first, search by author or #ID and borrow the book with option 4 using its numeric ID.
3. Log in as the second and borrow the same book. Show queue position under option 3.
4. Return the book as the first student using option 5. The next student can now claim it with option 4. The loan period is 14 days and the fine is Rs 2 per late day.
5. Show admin history and statistics. Restart to demonstrate persistence.

## Explain the code
- Launcher.java starts a separate MySQL instance on 127.0.0.1 port 13316 and stops it on exit. It leaves the usual MySQL service alone.
- Main.java handles menus and role access. A HashMap gives average constant-time ID lookup after loading the catalog. Keyword search scans the catalog and sorts matches by title. CompletableFuture runs statistics on a second connection.
- Library.java handles JDBC, password hashing, prepared statements and transactions. An ArrayDeque represents the FIFO queue ordered by database ticket. Archiving preserves loan history.
- schema.sql creates users, books, loans and waiting. The dream_library schema is created automatically.

## Verification and data
Run .\run.cmd test with the app closed. LibraryTest uses a temporary schema, races two borrowers for one copy and simulates a three-day delay to verify a Rs 6 fine. Look for PASS.

Keep local-db private. It contains persistent records and the generated database password. Never submit or commit it. For Workbench inspection while running, use TCP/IP, 127.0.0.1, port 13316, root and the local-db/password file value. Run SELECT * FROM dream_library.books;

This is a local training demo. Run one instance at a time. If startup fails, check port 13316 and local-db/*.err.
