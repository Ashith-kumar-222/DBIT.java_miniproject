package p1;

import java.util.Iterator;
import java.util.Map;

public class Digital_addressbook_miniproject 
{
    private static final int N = 3;
    private static final int SEARCH_ID = 102;
    private static final int DELETE_ID = 103;

    private static final ContactRecord[] CONTACTS_TO_ADD = 
    {
        new ContactRecord(101, "Arjun", "9876543210"),
        new ContactRecord(102, "Meera", "9988776654"),
        new ContactRecord(103, "Rohan", "9988776655")
    };

    private static class ContactRecord 
    {
        final String idText;
        final String name;
        final String phone;
        ContactRecord(int id, String name, String phone) 
        {
            this(Integer.toString(id), name, phone);
        }
        ContactRecord(String idText, String name, String phone) 
        {
            this.idText = idText;
            this.name = name;
            this.phone = phone;
        }
    }

    private static int parseContactId(String idText) throws InvalidContactException 
    {
        try 
        {
            int id = Integer.parseInt(idText);
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // Use the same clear message for non-numeric and non-positive IDs.
        }
        throw new InvalidContactException("Contact ID '" + idText + "' must be a positive whole number.");
    }

    private static void addContact(KeyValueStore<Integer, Contact> store, int id, Contact contact) throws DuplicateContactException 
    {
        if (id <= 0) 
            throw new IllegalArgumentException("Contact IDs must be positive.");
                Iterator<Map.Entry<Integer, Contact>> iterator = store.iterator();
        while (iterator.hasNext()) 
        {
            Map.Entry<Integer, Contact> entry = iterator.next();
            if (entry.getValue().getPhone().equals(contact.getPhone())) 
            {
                throw new DuplicateContactException("Phone number " + contact.getPhone()+ " is used by Contact IDs " + entry.getKey() + " and " + id + ".");
            }
        }
        store.add(id, contact);
    }

    private static void printContacts(KeyValueStore<Integer, Contact> store) 
    {
        Iterator<Map.Entry<Integer, Contact>> iterator = store.iterator();
        if (!iterator.hasNext()) 
        {
            System.out.println("No contacts are stored.");
            return;
        }
        while (iterator.hasNext()) 
        {
            Map.Entry<Integer, Contact> entry = iterator.next();
            System.out.println("ID: " + entry.getKey());
            System.out.println("Name: " + entry.getValue().getName());
            System.out.println("Phone: " + entry.getValue().getPhone());
        }
    }

    private static void run() 
    {
        try 
        {
            if (N < 1 || N > 100 || CONTACTS_TO_ADD.length != N) 
            {
                throw new IllegalArgumentException("N must be 1 to 100 and match the contact records and the ID values must be in range.");
            }

            KeyValueStore<Integer, Contact> addressBook = new KeyValueStore<>();
            for (ContactRecord record : CONTACTS_TO_ADD) 
            {
                int id = parseContactId(record.idText);
                Contact contact = new Contact(record.name, record.phone);
                addContact(addressBook, id, contact);
            }

            System.out.println("Total Contacts: " + addressBook.size());
            System.out.println("All Contacts:");
            printContacts(addressBook);

            System.out.println("\nSearch Result:");
            Contact found = addressBook.get(SEARCH_ID);
            if (found == null) 
            {
                System.out.println("Contact ID " + SEARCH_ID + " not found.");
            }
            else
            {
                System.out.println("Contact Found:");
                System.out.println("ID: " + SEARCH_ID);
                System.out.println("Name: " + found.getName());
                System.out.println("Phone: " + found.getPhone());
            }

            if (DELETE_ID != 0) 
            {
                Contact deleted = addressBook.remove(DELETE_ID);
                System.out.println("\nDelete Result:");
                if (deleted == null) 
                {
                    System.out.println("Contact ID " + DELETE_ID + " not found; nothing was deleted.");
                }
                else
                {
                    System.out.println("Contact deleted:");
                    System.out.println("ID: " + DELETE_ID);
                    System.out.println("Name: " + deleted.getName());
                    System.out.println("Phone: " + deleted.getPhone());
                }
                System.out.println("\nContacts Remaining: " + addressBook.size());
                printContacts(addressBook);
            }
        } 
        catch (DuplicateContactException e) 
        {
            System.out.println("DuplicateContactException: " + e.getMessage());
        } 
        catch (InvalidContactException e) 
        {
            System.out.println("InvalidContactException: " + e.getMessage());
        } 
        catch (IllegalArgumentException e) 
        {
            System.out.println("Invalid input: " + e.getMessage());
        }
    }
    public static void main(String[] args) 
    {
        run();
    }
}
