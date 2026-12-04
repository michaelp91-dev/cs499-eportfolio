import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Times the old last-name sort against the tree index.
 * Not a unit test. Run the main method and read the table.
 */
public class ContactServiceBenchmark {

    private static final int[] SIZES = {10_000, 100_000, 1_000_000};
    private static final int RUNS = 5;
    private static final long SEED = 499320L;
    private static final String[] FIRST_NAMES = {
            "Amy", "Ben", "Cara", "Dan", "Eve", "Finn", "Gia", "Hank"
    };

    public static void main(String[] args) {
        timeSize(1_000);
        System.out.println("Median milliseconds. Warmup is not included.");
        System.out.printf("%-10s %12s %12s %12s %12s %12s %12s%n",
                "Contacts", "Add map", "Add both", "List sort", "List tree", "Del map", "Del both");
        for (int size : SIZES) {
            double[] row = timeSize(size);
            System.out.printf("%-10d %12.2f %12.2f %12.2f %12.2f %12.2f %12.2f%n",
                    size, row[0], row[1], row[2], row[3], row[4], row[5]);
        }
    }

    private static double[] timeSize(int size) {
        List<Contact> people = generate(size, SEED);
        runOnce(people);

        double[] addMap = new double[RUNS];
        double[] addBoth = new double[RUNS];
        double[] listSort = new double[RUNS];
        double[] listTree = new double[RUNS];
        double[] delMap = new double[RUNS];
        double[] delBoth = new double[RUNS];

        int listRepeats = size >= 1_000_000 ? 2 : size >= 100_000 ? 5 : 20;

        for (int run = 0; run < RUNS; run++) {
            Map<String, Contact> map = new HashMap<>();
            long start = System.nanoTime();
            for (Contact contact : people) {
                map.put(contact.getContactId(), contact);
            }
            addMap[run] = millis(System.nanoTime() - start);

            ContactService service = new ContactService();
            start = System.nanoTime();
            for (Contact contact : people) {
                service.addContact(contact);
            }
            addBoth[run] = millis(System.nanoTime() - start);

            start = System.nanoTime();
            for (int repeat = 0; repeat < listRepeats; repeat++) {
                sortByLastName(map);
            }
            listSort[run] = millis(System.nanoTime() - start) / listRepeats;

            start = System.nanoTime();
            for (int repeat = 0; repeat < listRepeats; repeat++) {
                service.listByLastName();
            }
            listTree[run] = millis(System.nanoTime() - start) / listRepeats;

            start = System.nanoTime();
            for (Contact contact : people) {
                map.remove(contact.getContactId());
            }
            delMap[run] = millis(System.nanoTime() - start);

            start = System.nanoTime();
            for (Contact contact : people) {
                service.deleteContact(contact.getContactId());
            }
            delBoth[run] = millis(System.nanoTime() - start);
        }

        return new double[] {
                median(addMap), median(addBoth), median(listSort),
                median(listTree), median(delMap), median(delBoth)
        };
    }

    private static void runOnce(List<Contact> people) {
        Map<String, Contact> map = new HashMap<>();
        ContactService service = new ContactService();
        for (Contact contact : people) {
            map.put(contact.getContactId(), contact);
            service.addContact(contact);
        }
        sortByLastName(map);
        service.listByLastName();
        for (Contact contact : people) {
            map.remove(contact.getContactId());
            service.deleteContact(contact.getContactId());
        }
    }

    private static List<Contact> sortByLastName(Map<String, Contact> map) {
        List<Contact> copy = new ArrayList<>(map.values());
        copy.sort(Comparator.comparing(Contact::getLastName, ContactService.LAST_NAME_ORDER)
                .thenComparing(Contact::getContactId));
        return copy;
    }

    private static List<Contact> generate(int size, long seed) {
        Random random = new Random(seed);
        List<Contact> people = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String id = String.format("%010d", i);
            String first = FIRST_NAMES[random.nextInt(FIRST_NAMES.length)];
            String last = randomLastName(random);
            String phone = String.format("%010d", random.nextInt(1_000_000_000));
            people.add(new Contact(id, first, last, phone, "1 Main St"));
        }
        return people;
    }

    private static String randomLastName(Random random) {
        int length = 4 + random.nextInt(5);
        StringBuilder name = new StringBuilder(length);
        name.append((char) ('A' + random.nextInt(26)));
        for (int i = 1; i < length; i++) {
            name.append((char) ('a' + random.nextInt(26)));
        }
        if (random.nextInt(8) == 0) {
            name.setCharAt(0, Character.toLowerCase(name.charAt(0)));
        }
        return name.toString();
    }

    private static double millis(long nanos) {
        return nanos / 1_000_000.0;
    }

    private static double median(double[] values) {
        double[] copy = Arrays.copyOf(values, values.length);
        Arrays.sort(copy);
        return copy[copy.length / 2];
    }
}
