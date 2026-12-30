Digital Address Book Website

This is the original single-file Java web application, updated with a responsive
dashboard and contact add, find, update, delete, and restore actions. Contacts
include a required name and primary phone, plus optional alternate phone, email,
and group. It keeps the Contact, DuplicateContactException, and generic
KeyValueStore<K, V> classes.

Requirements
- JDK 17 or newer

Run
1. Double-click run.bat, or open a terminal in this folder and run: java App.java
2. Open http://localhost:8090
3. Stop the server with Ctrl+C in the terminal.

Use Add multiple contacts to enter one record per line in this format:
ID Name Phone [AlternatePhone] [Email] [group=GroupName]
Alternate phone, email, and group are optional. Names can contain spaces.
Example: 101 Arjun Kumar 9876543210 9123456780 arjun@example.com group=Work

Active contacts persist in contacts.properties. Deleted contacts persist in
deleted-contacts.properties for 30 days and are then purged automatically.
The All Contacts section supports live filtering, group filtering, and sorting.
Click a contact card to open details and edit or delete it. Find searches by
name, ID, phone, email, or group and shows clickable results. The Backup link
downloads a text backup that can be loaded into the bulk-entry box. Theme choice
is remembered by the browser.
