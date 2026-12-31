package p1;

public class Contact 
{
    private final String name;
    private final String phone;

    public Contact(String name, String phone) 
    throws InvalidContactException 
    {
        if (name == null || name.isBlank()) 
        {
            throw new InvalidContactException("Contact name is required.");
        }
        if (phone == null || !phone.matches("[0-9]{10}")) 
        {
            throw new InvalidContactException("Phone number must contain exactly 10 digits.");
        }
        this.name = name;
        this.phone = phone;
    }
    public String getName() { return name; }
    public String getPhone() { return phone; }
}
