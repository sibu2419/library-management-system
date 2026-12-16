import java.util.*;
import java.sql.*;
import java.util.concurrent.*;

// Handles console input and menus. Library performs the database operations.
public class Main {
    static final java.nio.charset.Charset OUTPUT = java.nio.charset.Charset.forName(
            System.getProperty("stdout.encoding", System.console() == null
                    ? java.nio.charset.Charset.defaultCharset().name() : System.console().charset().name()));
    static final Scanner input = new Scanner(System.in);
    static String ask(String label) {
        System.out.print(label+" > ");
        return input.nextLine().trim();
    }
    // Hide the password while typing when the terminal provides a Java console.
    static String password() {
        return System.console()==null ? ask("Password") : new String(System.console().readPassword("Password > "));
    }
    static int id() {
        int n=Integer.parseInt(ask("Book ID"));
        if(n<=0) throw new IllegalArgumentException("Enter a positive ID.");
        return n;
    }

    // Scan titles and authors without matching case. An empty search lists all books.
    static List<Library.Book> search(Collection<Library.Book> books,String query) {
        var matches=new ArrayList<Library.Book>();
        String key=query.toLowerCase(Locale.ROOT);
        for(var b:books)
            if((b.title()+" "+b.author()).toLowerCase(Locale.ROOT).contains(key)) matches.add(b);
        // Sort the results by title, then use the book ID to break ties.
        matches.sort(Comparator.comparing(Library.Book::title,String.CASE_INSENSITIVE_ORDER)
                .thenComparingInt(Library.Book::id));
        return matches;
    }
    // Use the catalog map to look up a book directly by ID.
    static List<Library.Book> search(Map<Integer,Library.Book> books,String query) {
        // Accept both 2 and #2. If no ID matches, try numeric titles such as 1984.
        if (query.matches("#?[0-9]+")) {
            String digits = query.startsWith("#") ? query.substring(1) : query;
            try {
                var book = books.get(Integer.parseInt(digits));
                if (book != null) return List.of(book);
            } catch (NumberFormatException ignored) {
                // A long numeric title can exceed the range of an integer ID.
            }
            if (query.startsWith("#")) return List.of();
        }
        return search(books.values(),query);
    }

    static void show(Library lib,String query) throws SQLException {
        var list = search(lib.catalog(),query);
        if (list.isEmpty()) {
            System.out.println("No matches.");
            return;
        }
        showBooks(list);
    }

    // Repeat the headings so a long catalog stays readable while scrolling.
    static void showBooks(List<Library.Book> books) {
        int[] widths = {4, 35, 24, 10};
        for (int i = 0; i < books.size(); i++) {
            if (i % 10 == 0) {
                System.out.printf("%nBooks %d-%d of %d%n", i + 1, Math.min(i + 10, books.size()), books.size());
                printRow(widths, "ID", "Title", "Author", "Free/Total");
                System.out.println("-".repeat(79));
            }
            var book = books.get(i);
            printRow(widths, String.valueOf(book.id()), book.title(), book.author(),
                    book.available() + "/" + book.copies());
        }
    }

    // Older Windows terminals cannot print some accents. Only simplify the displayed text.
    static String displayText(String text, java.nio.charset.Charset charset) {
        if (charset.newEncoder().canEncode(text)) return text;
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
    }

    // Keep long names and titles in their own columns on continuation lines.
    static void printRow(int[] widths, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            cells[i] = displayText(cells[i], OUTPUT);
        }
        boolean more;
        do {
            more = false;
            for (int i = 0; i < widths.length; i++) {
                int cut = Math.min(widths[i], cells[i].length());
                if (cut < cells[i].length()) {
                    int space = cells[i].lastIndexOf(' ', cut);
                    if (space > 0) cut = space;
                }
                if (i > 0) System.out.print("  ");
                System.out.printf("%-" + widths[i] + "s", cells[i].substring(0, cut));
                cells[i] = cells[i].substring(cut).stripLeading();
                if (!cells[i].isEmpty()) more = true;
            }
            System.out.println();
        } while (more);
    }

    // Admins see all loans. Students see only their own loans and reservations.
    static void history(Library lib,Library.User user) throws SQLException {
        // Estimate fines for open loans and show the saved fine for returned books.
        String sql="""
            SELECT student,book,title,issued,due,returned,
            IFNULL(IF(returned IS NULL,2*GREATEST(0,DATEDIFF(CURDATE(),due)),fine),0)
            FROM loans JOIN books ON books.id=book
            WHERE ? OR student=? ORDER BY loans.id DESC
            """;
        try(var p=lib.prepare(sql,user.admin(),user.name());var r=p.executeQuery()) {
            System.out.println("\n--- Loans ---");
            int[] widths = {10, 4, 14, 10, 10, 10, 9};
            if (!r.next()) {
                System.out.println("No loan history.");
            } else {
                printRow(widths, "Student", "ID", "Title", "Issued", "Due", "Returned", "Fine (Rs)");
                System.out.println("-".repeat(79));
                do {
                    printRow(widths, r.getString(1), r.getString(2), r.getString(3),
                            r.getString(4), r.getString(5), Objects.toString(r.getDate(6), "On loan"),
                            r.getString(7));
                } while (r.next());
            }
        }
        try(var p=lib.prepare("""
                SELECT student,book,title,pos FROM
                (SELECT student,book,ROW_NUMBER() OVER(PARTITION BY book ORDER BY ticket) pos FROM waiting) w
                JOIN books ON book=books.id WHERE ? OR student=? ORDER BY book,pos
                """,user.admin(),user.name());var r=p.executeQuery()) {
            System.out.println("\n--- Waitlist ---");
            // The query ranks everyone by ticket before filtering for the current student.
            int[] widths = {10, 4, 30, 8};
            if (!r.next()) {
                System.out.println("No pending reservations.");
            } else {
                printRow(widths, "Student", "ID", "Title", "Position");
                System.out.println("-".repeat(58));
                do {
                    printRow(widths, r.getString(1), r.getString(2), r.getString(3), r.getString(4));
                } while (r.next());
            }
        }
    }

    static void showMainMenu() {
        System.out.println("\n--- Main Menu ---");
        System.out.println("1. Login");
        System.out.println("2. Register student");
        System.out.println("0. Exit");
    }

    // The same option numbers have different actions for admins and students.
    static void showUserMenu(boolean admin) {
        System.out.println(admin ? "\n--- Admin Menu ---" : "\n--- Student Menu ---");
        System.out.println("1. Catalog");
        System.out.println("2. Search");
        if (admin) {
            System.out.println("3. All loans & waitlist");
            System.out.println("4. Add book");
            System.out.println("5. Edit book");
            System.out.println("6. Archive book");
            System.out.println("7. Statistics");
        } else {
            System.out.println("3. My loans & waitlist");
            System.out.println("4. Borrow / join queue");
            System.out.println("5. Return book");
            System.out.println("6. Leave queue");
        }
        System.out.println("0. Logout");
    }

    // Keep the user signed in until option 0 returns control to the main menu.
    static void menu(Library lib,Library.User user) throws Exception {
        boolean admin=user.admin();
        String name=user.name();
        System.out.println("Welcome, "+name);
        while(true) {
            try {
                showUserMenu(admin);
                String choice=ask("Choice");
                switch(choice) {
                    case "0" -> { return; }
                    case "1" -> show(lib,"");
                    case "2" -> show(lib,ask("Title, author or book ID (e.g. 2 or #2)"));
                    case "3" -> history(lib,user);
                    default -> {
                        if(admin) switch(choice) {
                            case "4","5" -> System.out.println(lib.save(choice.equals("4")?0:id(),
                                    ask("Title"),ask("Author"),Integer.parseInt(ask("Total copies"))));
                            case "6" -> System.out.println(lib.archive(id()));
                            case "7" -> {
                                // A separate connection loads loan statistics while the main thread counts students.
                                var report=CompletableFuture.supplyAsync(()->{
                                    try(var worker=new Library("dream_library")) {
                                        return "Active loans: "+worker.number("SELECT COUNT(*) FROM loans WHERE returned IS NULL")
                                            +" | Overdue: "+worker.number("SELECT COUNT(*) FROM loans WHERE returned IS NULL AND due<CURDATE()")
                                            +" | Fines assessed: Rs "+worker.number("SELECT COALESCE(SUM(fine),0) FROM loans");
                                    } catch(Exception e) { return "Report unavailable: "+e.getMessage(); }
                                });
                                System.out.println("Students: "+lib.number("SELECT COUNT(*) FROM users WHERE admin=0"));
                                // Wait for the background report before displaying the menu again.
                                System.out.println(report.join());
                            }
                            default -> System.out.println("Invalid option.");
                        }
                        else switch(choice) {
                            case "4" -> System.out.println(lib.borrow(name,id()));
                            case "5" -> System.out.println(lib.giveBack(name,id()));
                            case "6" -> {
                                int book=id();
                                System.out.println(lib.locked(book,()->lib.update(
                                    "DELETE FROM waiting WHERE student=? AND book=?",name,book)>0?"Removed.":"No reservation."));
                            }
                            default -> System.out.println("Invalid option.");
                        }
                    }
                }
            } catch(IllegalArgumentException | SQLException e) { error(e); }
        }
    }
    static void error(Exception e) {
        System.out.println(e instanceof NumberFormatException?"Enter a whole number.":e.getMessage());
    }
    public static void main(String[] args) throws Exception {
        try(var lib=new Library("dream_library")) {
            System.out.println("DREAM TEAM | Library Management");
            while(true) try {
                // Create the first admin and three sample books only when there are no accounts.
                if(lib.number("SELECT COUNT(*) FROM users")==0) {
                    System.out.println("First launch: create admin (password 8+ characters)");
                    lib.register(ask("Admin username"),password(),true);
                    lib.save(0,"Effective Java","Joshua Bloch",1);
                    lib.save(0,"Clean Code","Robert C. Martin",3);
                    lib.save(0,"Algorithms","Sedgewick and Wayne",2);
                }
                showMainMenu();
                switch(ask("Choice")) {
                    case "0" -> { return; }
                    case "1" -> menu(lib,lib.login(ask("Username"),password()));
                    case "2" -> { lib.register(ask("Student username"),password(),false); System.out.println("Registered."); }
                    default -> System.out.println("Invalid option.");
                }
            } catch(IllegalArgumentException | SQLException e) { error(e); }
        } catch(NoSuchElementException end) { System.out.println("Input closed."); }
    }
}
