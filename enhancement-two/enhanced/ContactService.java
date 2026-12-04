import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Manages a collection of Contact objects in memory.
 * <p>
 * This service provides methods to add, delete, and update contacts,
 * enforcing business-level rules such as the uniqueness of contact IDs.
 * <p>
 * Requirements:
 * 1. Use in-memory data structures.
 * 2. Add contacts with a unique ID.
 * 3. Delete contacts per contact ID.
 * 4. Update contact fields (firstName, lastName, Number, Address) per contact ID.
 */
public class ContactService {

    // ID lookup stays in the HashMap: expected O(1).
    private final Map<String, Contact> contacts;

    // Case-insensitive order, then the exact spelling so "Adams" and "adams"
    // stay as two keys. TreeMap is a red-black tree: insert, remove, and
    // find are O(log n). One last name holds a set of ids. Removal is O(1).
    static final Comparator<String> LAST_NAME_ORDER = (left, right) -> {
        int byCase = String.CASE_INSENSITIVE_ORDER.compare(left, right);
        if (byCase != 0) {
            return byCase;
        }
        return left.compareTo(right);
    };

    private final TreeMap<String, LinkedHashSet<String>> idsByLastName;

    /**
     * Constructs a new ContactService with an empty contact list.
     */
    public ContactService() {
        this.contacts = new HashMap<>();
        this.idsByLastName = new TreeMap<>(LAST_NAME_ORDER);
    }

    /**
     * Adds a new contact to the service.
     * Per requirements, the contact ID must be unique.
     *
     * @param contact The contact to add. Must not be null and must have a valid ID.
     * @return true if the contact was added successfully.
     * @throws IllegalArgumentException if the contact is null, contactId is null,
     * or if the contactId already exists in the service.
     */
    public boolean addContact(Contact contact) {
        if (contact == null || contact.getContactId() == null) {
            throw new IllegalArgumentException("Contact and Contact ID must not be null.");
        }

        // Enforce the "unique ID" requirement.
        if (contacts.containsKey(contact.getContactId())) {
            throw new IllegalArgumentException("Contact ID already exists.");
        }

        contacts.put(contact.getContactId(), contact);
        indexLastName(contact.getLastName(), contact.getContactId());
        return true;
    }

    /**
     * Deletes a contact from the service based on the contact ID.
     *
     * @param contactId The ID of the contact to delete.
     * @return true if a contact was found and deleted, false if no contact was found.
     */
    public boolean deleteContact(String contactId) {
        if (contactId == null) {
            return false;
        }

        Contact existing = contacts.get(contactId);
        if (existing == null) {
            return false;
        }
        unindexLastName(existing.getLastName(), contactId);
        contacts.remove(contactId);
        return true;
    }

    /**
     * Updates an existing contact's updatable fields.
     * The contact is identified by the contactId.
     *
     * @param contactId  The ID of the contact to update.
     * @param firstName  The new first name.
     * @param lastName   The new last name.
     * @param phone      The new phone number.
     * @param address    The new address.
     * @return true if the contact was found and updated, false if not found.
     * @throws IllegalArgumentException if any of the new field values violate
     * the Contact class's validation rules.
     */
    public boolean updateContact(String contactId, String firstName, String lastName, String phone, String address) {
        if (contactId == null) {
            return false;
        }

        // Retrieve the existing contact
        Contact contactToUpdate = contacts.get(contactId);

        if (contactToUpdate != null) {
            // Check every new value before changing the stored contact.
            // A bad phone must not leave a new last name behind.
            new Contact(contactToUpdate.getContactId(), firstName, lastName, phone, address);

            String previousLastName = contactToUpdate.getLastName();
            contactToUpdate.setFirstName(firstName);
            contactToUpdate.setLastName(lastName);
            contactToUpdate.setPhone(phone);
            contactToUpdate.setAddress(address);
            if (!previousLastName.equals(lastName)) {
                unindexLastName(previousLastName, contactId);
                indexLastName(lastName, contactId);
            }
            return true;
        }
        
        // Contact with the given ID was not found.
        return false;
    }

    /**
     * Retrieves a contact by its ID.
     * This is a helper method, primarily for testing purposes.
     *
     * @param contactId The ID of the contact to retrieve.
     * @return The Contact object, or null if not found.
     */
    public Contact getContact(String contactId) {
        return contacts.get(contactId);
    }

    /**
     * Returns the contacts in last-name order.
     * "adams" comes before "Zimmer". The walk visits every name, O(n).
     * Each id is then read from the map.
     * Contacts that share a last name stay in the order they were added.
     *
     * @return A new list of contacts, sorted by last name.
     */
    public List<Contact> listByLastName() {
        List<Contact> ordered = new ArrayList<>();
        for (LinkedHashSet<String> ids : idsByLastName.values()) {
            ordered.addAll(contactsFor(ids));
        }
        return ordered;
    }

    /**
     * Returns every contact with this last name. The tree find is O(log n).
     * The spelling must match, so "Adams" and "adams" are different names.
     *
     * @param lastName The last name to find.
     * @return A new list, or an empty list when the name is missing.
     */
    public List<Contact> findByLastName(String lastName) {
        if (lastName == null) {
            return new ArrayList<>();
        }
        return contactsFor(idsByLastName.get(lastName));
    }

    /**
     * Returns contacts whose last name starts with the prefix, in tree order.
     * Uses a range on the tree. "Sm" includes Smith and Smyth.
     * The range starts at the uppercase prefix so "SM" is not skipped.
     *
     * @param prefix The start of the last name.
     * @return A new list, or an empty list when nothing matches.
     */
    public List<Contact> findByLastNamePrefix(String prefix) {
        List<Contact> found = new ArrayList<>();
        if (prefix == null || prefix.isEmpty()) {
            return found;
        }
        char last = prefix.charAt(prefix.length() - 1);
        String end = prefix.substring(0, prefix.length() - 1) + (char) (last + 1);
        String start = prefix.toUpperCase();
        for (LinkedHashSet<String> ids : idsByLastName.subMap(start, true, end, false).values()) {
            found.addAll(contactsFor(ids));
        }
        return found;
    }

    private List<Contact> contactsFor(LinkedHashSet<String> ids) {
        List<Contact> found = new ArrayList<>();
        if (ids == null) {
            return found;
        }
        for (String id : ids) {
            Contact contact = contacts.get(id);
            if (contact != null) {
                found.add(contact);
            }
        }
        return found;
    }

    private void indexLastName(String lastName, String contactId) {
        idsByLastName.computeIfAbsent(lastName, key -> new LinkedHashSet<>()).add(contactId);
    }

    private void unindexLastName(String lastName, String contactId) {
        LinkedHashSet<String> ids = idsByLastName.get(lastName);
        if (ids == null) {
            return;
        }
        ids.remove(contactId);
        if (ids.isEmpty()) {
            idsByLastName.remove(lastName);
        }
    }
}