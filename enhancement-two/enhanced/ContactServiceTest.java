import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Test class for ContactService.java.
 * <p>
 * This class verifies that all requirements for the ContactService class are met.
 * It tests the ability to add, delete, and update contacts, and ensures
 * business rules (like unique IDs) are enforced.
 */
class ContactServiceTest {

    private ContactService service;
    private Contact contact1;
    private String validId;
    private String validFirstName;
    private String validLastName;
    private String validPhone;
    private String validAddress;

    /**
     * Sets up a new ContactService and a default valid Contact
     * before each test method is executed. This ensures test isolation.
     */
    @BeforeEach
    void setUp() {
        service = new ContactService();
        validId = "12345";
        validFirstName = "Jane";
        validLastName = "Doe";
        validPhone = "0987654321";
        validAddress = "100 Main St";
        contact1 = new Contact(validId, validFirstName, validLastName, validPhone, validAddress);
    }

    // --- Requirement 1: Add Contact Tests ---

    @Test
    @DisplayName("Successfully add a new contact")
    void testAddContactSuccess() {
        assertTrue(service.addContact(contact1));
        
        // Verify the contact was actually added and is correct
        Contact retrievedContact = service.getContact(validId);
        assertNotNull(retrievedContact);
        assertEquals(validFirstName, retrievedContact.getFirstName());
    }

    @Test
    @DisplayName("Fail to add a contact with a duplicate ID")
    void testAddContactDuplicateId() {
        service.addContact(contact1); // Add the contact first

        // Create a new contact object with the *same* ID
        Contact contact2 = new Contact(validId, "John", "Smith", "1112223333", "200 Side St");

        // Verify that adding the second contact throws an exception
        assertThrows(IllegalArgumentException.class, () -> {
            service.addContact(contact2);
        });
    }

    @Test
    @DisplayName("Fail to add a null contact")
    void testAddContactNull() {
        assertThrows(IllegalArgumentException.class, () -> {
            service.addContact(null);
        });
    }


    // --- Requirement 2: Delete Contact Tests ---

    @Test
    @DisplayName("Successfully delete an existing contact")
    void testDeleteContactSuccess() {
        service.addContact(contact1);
        assertNotNull(service.getContact(validId), "Contact should be present before delete");

        assertTrue(service.deleteContact(validId));
        assertNull(service.getContact(validId), "Contact should be null after delete");
    }

    @Test
    @DisplayName("Fail to delete a non-existent contact")
    void testDeleteContactNotFound() {
        service.addContact(contact1); // Add a different contact
        
        // Try to delete an ID that doesn't exist
        assertFalse(service.deleteContact("54321"));
        
        // Ensure the original contact is unharmed
        assertNotNull(service.getContact(validId));
    }


    // --- Requirement 3: Update Contact Tests ---

    @Test
    @DisplayName("Successfully update an existing contact")
    void testUpdateContactSuccess() {
        service.addContact(contact1);

        String newFirstName = "Janet";
        String newLastName = "Doeman";
        String newPhone = "1112223333";
        String newAddress = "101 Main St";

        assertTrue(service.updateContact(validId, newFirstName, newLastName, newPhone, newAddress));

        // Verify that all fields were updated correctly
        Contact updatedContact = service.getContact(validId);
        assertNotNull(updatedContact);
        assertEquals(newFirstName, updatedContact.getFirstName());
        assertEquals(newLastName, updatedContact.getLastName());
        assertEquals(newPhone, updatedContact.getPhone());
        assertEquals(newAddress, updatedContact.getAddress());
    }

    @Test
    @DisplayName("Fail to update a non-existent contact")
    void testUpdateContactNotFound() {
        service.addContact(contact1);
        
        // Try to update an ID that doesn't exist
        assertFalse(service.updateContact("54321", "New", "Name", "0000000000", "New Address"));
    }

    @Test
    @DisplayName("Fail to update a contact with invalid field data")
    void testUpdateContactFailsValidation() {
        service.addContact(contact1);
        
        // Try to update with an invalid first name (too long)
        assertThrows(IllegalArgumentException.class, () -> {
            service.updateContact(validId, "ThisNameIsWayTooLong", "Doe", "0987654321", "100 Main St");
        });

        // Try to update with an invalid phone number (not 10 digits)
        assertThrows(IllegalArgumentException.class, () -> {
            service.updateContact(validId, "Jane", "Doe", "123", "100 Main St");
        });

        // Try to update with a null address
        assertThrows(IllegalArgumentException.class, () -> {
            service.updateContact(validId, "Jane", "Doe", "0987654321", null);
        });

        // Verify that the original contact data was not corrupted
        Contact originalContact = service.getContact(validId);
        assertEquals(validFirstName, originalContact.getFirstName());
        assertEquals(validLastName, originalContact.getLastName());
    }

    // --- Last-name listing ---

    @Test
    @DisplayName("List contacts in last-name order, with a repeated last name")
    void testListByLastNameSortedWithDuplicate() {
        service.addContact(new Contact("3", "Amy", "Adams", "1111111111", "1 A St"));
        service.addContact(new Contact("1", "Cara", "Chen", "2222222222", "2 C St"));
        service.addContact(new Contact("2", "Ben", "Baker", "3333333333", "3 B St"));
        service.addContact(new Contact("4", "Ann", "Adams", "4444444444", "4 A St"));

        List<Contact> ordered = service.listByLastName();
        assertEquals(4, ordered.size());
        assertEquals("3", ordered.get(0).getContactId());
        assertEquals("4", ordered.get(1).getContactId());
        assertEquals("2", ordered.get(2).getContactId());
        assertEquals("1", ordered.get(3).getContactId());
        assertEquals("Adams", ordered.get(0).getLastName());
        assertEquals("Adams", ordered.get(1).getLastName());
        assertEquals("Baker", ordered.get(2).getLastName());
        assertEquals("Chen", ordered.get(3).getLastName());
    }

    @Test
    @DisplayName("Deleting one of two contacts with the same last name leaves the other")
    void testDeleteRemovesOnlyThatIdFromLastNameList() {
        service.addContact(new Contact("3", "Amy", "Adams", "1111111111", "1 A St"));
        service.addContact(new Contact("4", "Ann", "Adams", "4444444444", "4 A St"));
        service.addContact(new Contact("2", "Ben", "Baker", "3333333333", "3 B St"));

        assertTrue(service.deleteContact("3"));

        List<Contact> ordered = service.listByLastName();
        assertEquals(2, ordered.size());
        assertEquals("4", ordered.get(0).getContactId());
        assertEquals("2", ordered.get(1).getContactId());
        assertNull(service.getContact("3"));
    }

    @Test
    @DisplayName("Changing a last name moves that contact in the list")
    void testUpdateLastNameMovesContact() {
        service.addContact(new Contact("2", "Ben", "Baker", "3333333333", "3 B St"));
        service.addContact(new Contact("1", "Cara", "Chen", "2222222222", "2 C St"));

        assertTrue(service.updateContact("2", "Ben", "Chen", "3333333333", "3 B St"));

        List<Contact> ordered = service.listByLastName();
        assertEquals(2, ordered.size());
        assertEquals("1", ordered.get(0).getContactId());
        assertEquals("2", ordered.get(1).getContactId());
        assertEquals("Chen", ordered.get(0).getLastName());
        assertEquals("Chen", ordered.get(1).getLastName());
    }

    @Test
    @DisplayName("A shared last name does not make an update hit the other contact")
    void testUpdateByIdDoesNotChangeTheOtherPersonWithThatName() {
        service.addContact(new Contact("10", "Amy", "Smith", "1111111111", "1 A St"));
        service.addContact(new Contact("11", "Ann", "Smith", "2222222222", "2 A St"));

        assertTrue(service.updateContact("10", "Amy", "Smith", "9999999999", "9 A St"));

        assertEquals("9999999999", service.getContact("10").getPhone());
        assertEquals("2222222222", service.getContact("11").getPhone());
        assertEquals(2, service.listByLastName().size());
    }

    @Test
    @DisplayName("Find a last name, including several people and a missing name")
    void testFindByLastName() {
        service.addContact(new Contact("10", "Amy", "Smith", "1111111111", "1 A St"));
        service.addContact(new Contact("11", "Ann", "Smith", "2222222222", "2 A St"));
        service.addContact(new Contact("12", "Ben", "Baker", "3333333333", "3 B St"));

        List<Contact> smiths = service.findByLastName("Smith");
        assertEquals(2, smiths.size());
        assertEquals("10", smiths.get(0).getContactId());
        assertEquals("11", smiths.get(1).getContactId());
        assertTrue(service.findByLastName("Nobody").isEmpty());
        assertTrue(service.findByLastName(null).isEmpty());
    }

    @Test
    @DisplayName("Prefix search returns the Sm names and leaves the others out")
    void testFindByLastNamePrefix() {
        service.addContact(new Contact("1", "Sam", "small", "1111111111", "1 A St"));
        service.addContact(new Contact("2", "Sue", "Smith", "2222222222", "2 A St"));
        service.addContact(new Contact("3", "Sid", "Smyth", "3333333333", "3 A St"));
        service.addContact(new Contact("4", "Bea", "Baker", "4444444444", "4 B St"));
        service.addContact(new Contact("5", "Ned", "Snap", "5555555555", "5 C St"));

        List<Contact> matches = service.findByLastNamePrefix("Sm");
        assertEquals(3, matches.size());
        assertEquals("1", matches.get(0).getContactId());
        assertEquals("2", matches.get(1).getContactId());
        assertEquals("3", matches.get(2).getContactId());
        assertTrue(service.findByLastNamePrefix("Zz").isEmpty());
        assertTrue(service.findByLastNamePrefix("").isEmpty());
    }

    @Test
    @DisplayName("Prefix Sm includes the name SM")
    void testPrefixIncludesUppercaseSpelling() {
        service.addContact(new Contact("1", "Sam", "SM", "1111111111", "1 A St"));
        service.addContact(new Contact("2", "Bea", "Baker", "2222222222", "2 B St"));

        List<Contact> matches = service.findByLastNamePrefix("Sm");
        assertEquals(1, matches.size());
        assertEquals("SM", matches.get(0).getLastName());
    }

    @Test
    @DisplayName("A bad phone does not keep a new last name")
    void testInvalidUpdateChangesNothing() {
        service.addContact(contact1);

        assertThrows(IllegalArgumentException.class, () -> {
            service.updateContact(validId, "Janet", "Doeman", "123", "101 Main St");
        });

        Contact stored = service.getContact(validId);
        assertEquals(validFirstName, stored.getFirstName());
        assertEquals(validLastName, stored.getLastName());
        assertEquals(validPhone, stored.getPhone());
        assertEquals(validAddress, stored.getAddress());
        List<Contact> ordered = service.listByLastName();
        assertEquals(1, ordered.size());
        assertEquals("Doe", ordered.get(0).getLastName());
    }

    @Test
    @DisplayName("adams sorts before Zimmer, and different case stays two names")
    void testCaseInsensitiveOrderKeepsDistinctSpellings() {
        service.addContact(new Contact("9", "Zed", "Zimmer", "1111111111", "1 Z St"));
        service.addContact(new Contact("8", "Ada", "adams", "2222222222", "2 A St"));
        service.addContact(new Contact("7", "Ann", "Adams", "3333333333", "3 A St"));

        List<Contact> ordered = service.listByLastName();
        assertEquals(3, ordered.size());
        assertEquals("Adams", ordered.get(0).getLastName());
        assertEquals("adams", ordered.get(1).getLastName());
        assertEquals("Zimmer", ordered.get(2).getLastName());
        assertEquals(1, service.findByLastName("Adams").size());
        assertEquals(1, service.findByLastName("adams").size());
    }
}