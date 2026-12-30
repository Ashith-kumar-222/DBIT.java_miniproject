import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Scanner;

/** Original Problem console program: N contacts followed by an ID to retrieve. */
public class Digital_addressbook_miniproject {
    static class Contact {
        private final String name;
        private final String phone;

        Contact(String name, String phone) {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Contact name is required.");
            if (phone == null || !phone.matches("[0-9]{10}"))
                throw new IllegalArgumentException("Phone number must contain exactly 10 digits.");
            this.name = name;
            this.phone = phone;
        }

        String getName() { return name; }
        String getPhone() { return phone; }
    }

    static class DuplicateContactException extends Exception {
        DuplicateContactException(String message) { super(message); }
    }

    static class KeyValueStore<K, V> {
        private final Map<K, V> records = new LinkedHashMap<>();

        void add(K key, V value) throws DuplicateContactException {
            if (records.containsKey(key))
                throw new DuplicateContactException("Contact ID " + key + " already exists.");
            records.put(key, value);
        }

        V get(K key) { return records.get(key); }
        Iterator<Map.Entry<K, V>> iterator() { return records.entrySet().iterator(); }
    }

    static int positiveId(String value) {
        try {
            int id = Integer.parseInt(value);
            if (id > 0) return id;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Contact IDs must be positive whole numbers and should be within the valid range.");
    }

    static void addContact(KeyValueStore<Integer, Contact> store, int id, Contact contact)
            throws DuplicateContactException {
        if (store.get(id) != null)
            throw new DuplicateContactException("Contact ID " + id + " already exists.");

        Iterator<Map.Entry<Integer, Contact>> iterator = store.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getValue().getPhone().equals(contact.getPhone()))
                throw new DuplicateContactException("Phone number " + contact.getPhone() + " already exists.");
        }
        store.add(id, contact);
    }

    static String nextNonEmptyLine(Scanner input) {
        while (input.hasNextLine()) {
            String line = input.nextLine().trim();
            if (!line.isEmpty()) return line;
        }
        throw new IllegalArgumentException("Input ended before all required values were provided.");
    }

    static void run(Scanner input) {
        try {
            int count = Integer.parseInt(nextNonEmptyLine(input));
            if (count < 1 || count > 100)
                throw new IllegalArgumentException("Number of contacts must be from 1 to 100.");

            KeyValueStore<Integer, Contact> contacts = new KeyValueStore<>();
            for (int i = 0; i < count; i++) {
                String[] fields = nextNonEmptyLine(input).split("\\s+");
                if (fields.length < 3)
                    throw new IllegalArgumentException("Each contact line needs an ID, name, and phone number.");

                int id = positiveId(fields[0]);
                String phone = fields[fields.length - 1];
                String name = String.join(" ", java.util.Arrays.copyOfRange(fields, 1, fields.length - 1));
                addContact(contacts, id, new Contact(name, phone));
            }

            int searchId = positiveId(nextNonEmptyLine(input));
            Contact found = contacts.get(searchId);

            int storedCount = 0;
            Iterator<Map.Entry<Integer, Contact>> iterator = contacts.iterator();
            while (iterator.hasNext()) {
                iterator.next();
                storedCount++;
            }

            System.out.println("Total Contacts: " + storedCount);
            if (found == null) {
                System.out.println("Contact ID " + searchId + " not found.");
            } else {
                System.out.println("Contact Found:");
                System.out.println("ID: " + searchId);
                System.out.println("Name: " + found.getName());
                System.out.println("Phone: " + found.getPhone());
            }
        } catch (DuplicateContactException e) {
            System.out.println("DuplicateContactException: " + e.getMessage());
        } catch (IllegalArgumentException e) {
            System.out.println("Invalid input: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        run(new Scanner(System.in));
    }
}
