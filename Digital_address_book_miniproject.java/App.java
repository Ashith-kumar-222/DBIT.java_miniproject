import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Problem 30: Digital Address Book Using Generic Key-Value Storage. Run: java App.java */
public class App {

    static class Contact {
        private final String name, phone, alternatePhone, email, group; // phone numbers are stored as strings
        Contact(String name, String phone) {
            this(name, phone, "", "");
        }
        Contact(String name, String phone, String alternatePhone, String email) {
            this(name, phone, alternatePhone, email, "Personal");
        }
        Contact(String name, String phone, String alternatePhone, String email, String group) {
            if (name.isBlank()) throw new IllegalArgumentException("Name is required.");
            if (!phone.matches("[0-9]{10}"))
                throw new IllegalArgumentException("Phone number must contain exactly 10 digits.");
            if (!alternatePhone.isBlank() && !alternatePhone.matches("[0-9]{10}"))
                throw new IllegalArgumentException("Alternate phone number must contain exactly 10 digits.");
            if (!email.isBlank() && !email.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"))
                throw new IllegalArgumentException("Enter a valid email address.");
            if (group.isBlank() || group.contains("\n") || group.contains("\r"))
                throw new IllegalArgumentException("Contact group is required.");
            this.name = name;
            this.phone = phone;
            this.alternatePhone = alternatePhone;
            this.email = email;
            this.group = group.trim();
        }
        String getName() { return name; }
        String getPhone() { return phone; }
        String getAlternatePhone() { return alternatePhone; }
        String getEmail() { return email; }
        String getGroup() { return group; }
    }

    static class DuplicateContactException extends Exception {
        DuplicateContactException(String message) { super(message); }
    }

    static class DeletedContact {
        final Contact contact;
        final long deletedAt;
        DeletedContact(Contact contact, long deletedAt) {
            this.contact = contact;
            this.deletedAt = deletedAt;
        }
    }

    static class KeyValueStore<K, V> {
        private final Map<K, V> records = new LinkedHashMap<>();
        void add(K key, V value) throws DuplicateContactException {
            if (records.containsKey(key))
                throw new DuplicateContactException("Contact ID " + key + " already exists.");
            records.put(key, value);
        }
        V get(K key) { return records.get(key); }
        void update(K key, V value) {
            if (!records.containsKey(key)) throw new IllegalArgumentException("Contact ID " + key + " not found.");
            records.put(key, value);
        }
        boolean remove(K key) { return records.remove(key) != null; }
        int size() { return records.size(); }
        Iterator<Map.Entry<K, V>> iterator() { return records.entrySet().iterator(); }
    }

    static KeyValueStore<Integer, Contact> book = new KeyValueStore<>();
    static final Map<Integer, DeletedContact> recentlyDeleted = new LinkedHashMap<>();
    static final long RETENTION_DAYS = 30;
    static final long RETENTION_MILLIS = RETENTION_DAYS * 24 * 60 * 60 * 1000;
    static final Path DELETED_FILE = Path.of("deleted-contacts.properties");
    static final Path CONTACTS_FILE = Path.of("contacts.properties");
    static final String SAMPLE = "2\n101 Arjun 9876543210\n102 Meera 9123456780\n102";

    static void loadDeleted() throws IOException {
        if (!Files.exists(DELETED_FILE)) return;
        Properties saved = new Properties();
        try (var in = Files.newInputStream(DELETED_FILE)) { saved.load(in); }
        Base64.Decoder decoder = Base64.getUrlDecoder();
        for (String key : saved.stringPropertyNames()) {
            if (!key.endsWith(".deletedAt")) continue;
            try {
                int id = Integer.parseInt(key.substring(0, key.length() - ".deletedAt".length()));
                String name = new String(decoder.decode(saved.getProperty(id + ".name")), StandardCharsets.UTF_8);
                String phone = new String(decoder.decode(saved.getProperty(id + ".phone")), StandardCharsets.UTF_8);
                String alternate = new String(decoder.decode(saved.getProperty(id + ".alternate", "")), StandardCharsets.UTF_8);
                String email = new String(decoder.decode(saved.getProperty(id + ".email", "")), StandardCharsets.UTF_8);
                long deletedAt = Long.parseLong(saved.getProperty(key));
                String group = new String(decoder.decode(saved.getProperty(id + ".group", "")), StandardCharsets.UTF_8);
                recentlyDeleted.put(id, new DeletedContact(new Contact(name, phone, alternate, email, group.isBlank() ? "Personal" : group), deletedAt));
            } catch (RuntimeException ignored) {
                // Skip a damaged record and continue loading the remaining archive.
            }
        }
        purgeExpired();
    }

    static void saveDeleted() throws IOException {
        Properties saved = new Properties();
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        for (Map.Entry<Integer, DeletedContact> entry : recentlyDeleted.entrySet()) {
            int id = entry.getKey();
            DeletedContact deleted = entry.getValue();
            saved.setProperty(id + ".name", encoder.encodeToString(deleted.contact.getName().getBytes(StandardCharsets.UTF_8)));
            saved.setProperty(id + ".phone", encoder.encodeToString(deleted.contact.getPhone().getBytes(StandardCharsets.UTF_8)));
            saved.setProperty(id + ".alternate", encoder.encodeToString(deleted.contact.getAlternatePhone().getBytes(StandardCharsets.UTF_8)));
            saved.setProperty(id + ".email", encoder.encodeToString(deleted.contact.getEmail().getBytes(StandardCharsets.UTF_8)));
            saved.setProperty(id + ".group", encoder.encodeToString(deleted.contact.getGroup().getBytes(StandardCharsets.UTF_8)));
            saved.setProperty(id + ".deletedAt", Long.toString(deleted.deletedAt));
        }
        try (var out = Files.newOutputStream(DELETED_FILE)) { saved.store(out, "Recently deleted contacts; retained for 30 days"); }
    }

    static void loadContacts() throws IOException {
        if (!Files.exists(CONTACTS_FILE)) return;
        Properties saved = new Properties();
        try (var in = Files.newInputStream(CONTACTS_FILE)) { saved.load(in); }
        Base64.Decoder decoder = Base64.getUrlDecoder();
        List<Integer> ids = saved.stringPropertyNames().stream()
                .filter(key -> key.endsWith(".id")).map(key -> Integer.parseInt(key.substring(0, key.length() - 3))).sorted().toList();
        for (int id : ids) {
            try {
                String prefix = id + ".";
                Contact contact = new Contact(decode(saved, decoder, prefix + "name"), decode(saved, decoder, prefix + "phone"),
                        decode(saved, decoder, prefix + "alternate"), decode(saved, decoder, prefix + "email"),
                        decode(saved, decoder, prefix + "group"));
                book.add(id, contact);
            } catch (RuntimeException | DuplicateContactException ignored) {
                // Skip a damaged record and continue loading the remaining contacts.
            }
        }
    }

    static String decode(Properties saved, Base64.Decoder decoder, String key) {
        return new String(decoder.decode(saved.getProperty(key, "")), StandardCharsets.UTF_8);
    }

    static void saveContacts() throws IOException {
        Properties saved = new Properties();
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        Iterator<Map.Entry<Integer, Contact>> iterator = book.iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Contact> entry = iterator.next();
            int id = entry.getKey();
            Contact contact = entry.getValue();
            String prefix = id + ".";
            saved.setProperty(prefix + "id", Integer.toString(id));
            saved.setProperty(prefix + "name", encode(encoder, contact.getName()));
            saved.setProperty(prefix + "phone", encode(encoder, contact.getPhone()));
            saved.setProperty(prefix + "alternate", encode(encoder, contact.getAlternatePhone()));
            saved.setProperty(prefix + "email", encode(encoder, contact.getEmail()));
            saved.setProperty(prefix + "group", encode(encoder, contact.getGroup()));
        }
        try (var out = Files.newOutputStream(CONTACTS_FILE)) { saved.store(out, "Digital address book contacts"); }
    }

    static String encode(Base64.Encoder encoder, String value) {
        return encoder.encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    static void purgeExpired() throws IOException {
        long cutoff = System.currentTimeMillis() - RETENTION_MILLIS;
        boolean changed = recentlyDeleted.values().removeIf(deleted -> deleted.deletedAt <= cutoff);
        if (changed) saveDeleted();
    }

    static long daysRemaining(DeletedContact deleted) {
        long remaining = RETENTION_MILLIS - (System.currentTimeMillis() - deleted.deletedAt);
        return Math.max(0, (remaining + 86_399_999) / 86_400_000);
    }

    static String deletedDate(long timestamp) {
        return Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("dd MMM yyyy"));
    }

    static List<Map.Entry<Integer, Contact>> searchContacts(String query) {
        String term = query.trim().toLowerCase(Locale.ROOT);
        List<Map.Entry<Integer, Contact>> results = new ArrayList<>();
        Iterator<Map.Entry<Integer, Contact>> iterator = book.iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Contact> entry = iterator.next();
            Contact c = entry.getValue();
            String haystack = (entry.getKey() + " " + c.getName() + " " + c.getPhone() + " " + c.getAlternatePhone()
                    + " " + c.getEmail() + " " + c.getGroup()).toLowerCase(Locale.ROOT);
            if (haystack.contains(term)) results.add(Map.entry(entry.getKey(), c));
        }
        return results;
    }

    static String backupText() {
        StringBuilder backup = new StringBuilder();
        Iterator<Map.Entry<Integer, Contact>> iterator = book.iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Contact> entry = iterator.next();
            Contact c = entry.getValue();
            backup.append(entry.getKey()).append(' ').append(c.getName()).append(' ').append(c.getPhone());
            if (!c.getAlternatePhone().isBlank()) backup.append(' ').append(c.getAlternatePhone());
            if (!c.getEmail().isBlank()) backup.append(' ').append(c.getEmail());
            backup.append(" group=").append(c.getGroup().replaceAll("\\s+", "-"));
            backup.append(System.lineSeparator());
        }
        return backup.toString();
    }

    static int positive(String text) {
        try {
            int value = Integer.parseInt(text);
            if (value > 0) return value;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("N and contact IDs must be positive whole numbers.");
    }

    static String find(KeyValueStore<Integer, Contact> store, int id) {
        Contact c = store.get(id);
        if (c == null) return "Contact ID " + id + " not found.";
        String details = "Contact Found:\nID: " + id + "\nName: " + c.getName() + "\nPhone: " + c.getPhone();
        if (!c.getAlternatePhone().isBlank()) details += "\nAlternate Phone: " + c.getAlternatePhone();
        if (!c.getEmail().isBlank()) details += "\nEmail: " + c.getEmail();
        return details;
    }

    static void addTo(KeyValueStore<Integer, Contact> store, int id, Contact c) throws DuplicateContactException {
        if (store.size() >= 100) throw new IllegalArgumentException("The limit is 100 contacts.");
        store.add(id, c);
    }

    static Contact parseBulkContact(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length < 3) throw new IllegalArgumentException("Each line needs an ID, name, and primary phone number.");
        int end = parts.length;
        String group = "Personal";
        if (end > 2 && parts[end - 1].toLowerCase(Locale.ROOT).startsWith("group=")) {
            group = parts[--end].substring("group=".length()).replace('-', ' ');
            if (group.isBlank()) throw new IllegalArgumentException("Group value cannot be empty.");
        }
        String email = "";
        if (end > 2 && parts[end - 1].contains("@")) email = parts[--end];
        String alternate = "";
        if (end > 3 && parts[end - 1].matches("[0-9]{10}") && parts[end - 2].matches("[0-9]{10}"))
            alternate = parts[--end];
        if (end < 3) throw new IllegalArgumentException("Each line needs an ID, name, and primary phone number.");
        String name = String.join(" ", Arrays.copyOfRange(parts, 1, end - 1));
        return new Contact(name, parts[end - 1], alternate, email, group);
    }

    static String addMultiple(String input) throws DuplicateContactException {
        List<String> lines = input.lines().map(String::trim).filter(line -> !line.isEmpty()).toList();
        if (lines.isEmpty()) throw new IllegalArgumentException("Enter at least one contact.");
        if (lines.size() > 100 || book.size() + lines.size() > 100)
            throw new IllegalArgumentException("The address book limit is 100 contacts.");
        LinkedHashMap<Integer, Contact> batch = new LinkedHashMap<>();
        for (String line : lines) {
            String[] parts = line.split("\\s+");
            int id = positive(parts[0]);
            if (book.get(id) != null || batch.containsKey(id))
                throw new DuplicateContactException("Contact ID " + id + " already exists.");
            batch.put(id, parseBulkContact(line));
        }
        for (Map.Entry<Integer, Contact> entry : batch.entrySet()) addTo(book, entry.getKey(), entry.getValue());
        return "Added " + batch.size() + (batch.size() == 1 ? " contact." : " contacts.") + " Total contacts: " + book.size() + ".";
    }

    /** Handles the problem's input format. A valid input is also shown in the address book. */
    static String process(String input) throws DuplicateContactException {
        List<String> lines = input.lines().map(String::trim).filter(s -> !s.isEmpty()).toList();
        if (lines.isEmpty()) throw new IllegalArgumentException("Input is empty.");
        int n = positive(lines.get(0));
        if (n > 100 || lines.size() != n + 2)
            throw new IllegalArgumentException("Give N (1 to 100), N contact lines, then the ID to find.");
        KeyValueStore<Integer, Contact> store = new KeyValueStore<>();
        for (int i = 1; i <= n; i++) {
            String[] p = lines.get(i).split("\\s+");
            if (p.length < 3) throw new IllegalArgumentException("Each line needs ID, name and phone.");
            String name = String.join(" ", Arrays.copyOfRange(p, 1, p.length - 1));
            addTo(store, positive(p[0]), new Contact(name, p[p.length - 1]));
        }
        String result = find(store, positive(lines.get(n + 1)));
        book = store;
        return "Total Contacts: " + store.size() + "\n" + result;
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static final String PAGE = """
        <!DOCTYPE html><html lang="en"><head><meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1"><title>Digital Address Book</title>
        <style>
        :root{color-scheme:light;--ink:#172b4d;--muted:#63748b;--line:#e3eaf2;--blue:#2257d6;--navy:#142640;--bg:#f4f7fb;--mint:#e9f7f2}
        *{box-sizing:border-box}html{scroll-behavior:smooth}body{margin:0;font-family:Inter,"Segoe UI",system-ui,sans-serif;background:var(--bg);color:var(--ink)}
        header{height:72px;background:#fff;border-bottom:1px solid var(--line);display:flex;align-items:center;justify-content:space-between;padding:0 max(24px,calc(50% - 590px));position:sticky;top:0;z-index:2}
        .brand{display:flex;align-items:center;gap:12px;font-weight:750;letter-spacing:-.3px}.brandmark{width:38px;height:38px;border-radius:12px;background:var(--blue);color:#fff;display:grid;place-items:center;font-size:18px}
        nav{display:flex;gap:25px}nav a{font-size:14px;color:var(--muted);text-decoration:none;font-weight:600}nav a:hover{color:var(--blue)}
        .hero{background:linear-gradient(115deg,#142640,#213f67);color:#fff;padding:43px max(24px,calc(50% - 590px)) 48px}.eyebrow{text-transform:uppercase;font-size:11px;letter-spacing:1.5px;color:#b9c9df;font-weight:700}.hero h1{font-size:clamp(28px,4vw,38px);letter-spacing:-1px;margin:9px 0}.hero p{color:#cad5e4;margin:0;font-size:15px}.stats{display:flex;gap:12px;margin-top:27px}.stat{min-width:160px;background:#ffffff12;border:1px solid #ffffff24;border-radius:13px;padding:13px 16px}.stat b{display:block;font-size:22px}.stat span{font-size:12px;color:#cfdaea}
        main{max-width:1220px;margin:auto;padding:28px 24px 54px;display:grid;grid-template-columns:repeat(12,minmax(0,1fr));gap:18px}.panel{background:#fff;border:1px solid var(--line);border-radius:16px;padding:22px;box-shadow:0 5px 18px #14264008}.add{grid-column:span 5}.lookup{grid-column:span 7}.wide{grid-column:1/-1}.panel-head{display:flex;justify-content:space-between;gap:12px;align-items:flex-start;margin-bottom:17px}.panel h2{font-size:17px;margin:0 0 5px;letter-spacing:-.2px}.sub{font-size:13px;color:var(--muted);margin:0;line-height:1.5}.tag{background:#eef3ff;color:var(--blue);font-size:11px;font-weight:700;padding:6px 9px;border-radius:20px;white-space:nowrap}
        label{display:block;font-size:12px;font-weight:650;color:#43546b;margin:13px 0 6px}input,textarea{width:100%;font:inherit;font-size:14px;padding:11px 12px;border:1px solid #d9e2ed;border-radius:9px;background:#fff;color:var(--ink);outline:0}input:focus,textarea:focus{border-color:#6c91ee;box-shadow:0 0 0 3px #2257d61b}textarea{resize:vertical;line-height:1.55}.row{display:grid;grid-template-columns:1fr 1fr;gap:12px}.actions{display:flex;gap:9px;align-items:center;margin-top:16px}.btn{font:inherit;font-size:13px;font-weight:700;background:var(--blue);color:#fff;border:0;border-radius:9px;padding:10px 15px;cursor:pointer;text-decoration:none;display:inline-flex;justify-content:center;align-items:center}.btn:hover{background:#1746b8}.btn.secondary{background:#edf2f8;color:#40536d}.btn.secondary:hover{background:#e0e8f2}.btn.danger{background:#fff1f0;color:#bd3d35}.btn.danger:hover{background:#ffe4e1}.btn.small{padding:7px 10px;font-size:12px}
        .result{border:1px solid #cde8df;background:var(--mint);border-radius:13px;padding:17px 19px;margin-bottom:18px}.result h2{margin:0 0 7px}.result pre{margin:0;color:#244b40;white-space:pre-wrap;font:13px/1.6 ui-monospace,SFMono-Regular,Consolas,monospace}.result.error{background:#fff4f1;border-color:#f3d4cd}.result.error pre{color:#933c32}
        .contact-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(245px,1fr));gap:12px}.contact{border:1px solid var(--line);border-radius:13px;padding:15px;display:flex;gap:12px;align-items:center;min-width:0}.av{width:43px;height:43px;flex:none;border-radius:13px;background:#eaf0ff;color:var(--blue);display:grid;place-items:center;font-weight:750}.contact-info{min-width:0;flex:1}.contact-info b{display:block;font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.contact-info span,.contact-info small{display:block;color:var(--muted);font-size:12px;margin-top:3px}.contact-tools{display:flex;flex-direction:column;gap:5px}.contact-tools form{margin:0}.empty{border:1px dashed #cfdae7;border-radius:12px;padding:24px;text-align:center;color:var(--muted);font-size:13px}.hint{font-size:12px;color:var(--muted);line-height:1.6;margin:0 0 12px}
        .contact-card{cursor:pointer;transition:transform .15s,box-shadow .15s}.contact-card:hover{transform:translateY(-2px);box-shadow:0 8px 20px #14264014}.contact-card[hidden]{display:none}.toolbar{display:grid;grid-template-columns:1fr 190px 160px;gap:10px;margin-bottom:15px}.toolbar select{font:inherit;padding:10px;border:1px solid #d9e2ed;border-radius:9px;background:#fff;color:var(--ink)}
        dialog{width:min(480px,calc(100% - 28px));border:1px solid var(--line);border-radius:17px;padding:23px;color:var(--ink);background:#fff;box-shadow:0 24px 70px #09172c40}dialog::backdrop{background:#0d1b2dcc}.dialog-head{display:flex;align-items:flex-start;justify-content:space-between;gap:12px}.dialog-head h2{margin:12px 0 4px}dialog dl{display:grid;grid-template-columns:145px 1fr;gap:10px;margin:20px 0}dialog dt{color:var(--muted);font-size:13px}dialog dd{margin:0;font-size:14px;overflow-wrap:anywhere}dialog form{margin:0}
        body.dark{--ink:#e7edf7;--muted:#a7b4c7;--line:#33435a;--bg:#101a29;--mint:#1c3c35}body.dark header,body.dark .panel,body.dark dialog{background:#172437;color:var(--ink)}body.dark input,body.dark textarea,body.dark select{background:#111c2b;color:var(--ink);border-color:#3b4a61}body.dark .contact{background:#172437}body.dark .tag{background:#223552;color:#b8caff}body.dark .result pre{color:#c6eee2}body.dark .result.error{background:#442a2a}body.dark .result.error pre{color:#ffd0c9}body.dark .av{background:#263b5e;color:#c3d5ff}
        @media(max-width:760px){header{height:auto;min-height:64px;padding:12px 20px;align-items:flex-start;gap:12px;flex-direction:column}nav{gap:15px;flex-wrap:wrap}.hero{padding:32px 20px}.stats{flex-wrap:wrap}main{padding:18px 14px 40px;gap:13px}.add,.lookup{grid-column:1/-1}.row{grid-template-columns:1fr}.toolbar{grid-template-columns:1fr}.panel{padding:18px}}
        </style></head><body>
        <header><div class="brand"><span class="brandmark">A</span>Addressbook<span style="font-weight:450;color:#8795a8">/ Workspace</span></div><nav><a href="#contacts">Contacts</a><a href="#add">Add contact</a><a href="#find">Lookup</a><a href="#deleted">Recently deleted</a><a href="#bulk">Add multiple</a><a href="/backup">Backup</a><button class="btn secondary small" type="button" onclick="toggleTheme()">Theme</button></nav></header>
        <div class="hero"><div class="eyebrow">Contact management</div><h1>Your network, organized.</h1><p>A simple workspace for keeping business contacts easy to find and up to date.</p><div class="stats"><div class="stat"><b>{COUNT}</b><span>Contacts stored</span></div><div class="stat"><b>{GROUP_COUNT}</b><span>Contact groups</span></div><div class="stat"><b>{EMAIL_COUNT}</b><span>With email address</span></div></div></div>
        <main>{OUTPUT}
        <section id="add" class="panel add"><div class="panel-head"><div><h2>Add a contact</h2><p class="sub">Create a new record with a unique ID.</p></div><span class="tag">NEW RECORD</span></div>
        <form method="post"><input type="hidden" name="action" value="add"><div class="row"><div><label>Contact ID</label><input name="id" inputmode="numeric" placeholder="e.g. 101" required></div><div><label>Full name</label><input name="name" placeholder="e.g. Arjun Kumar" required></div></div><label>Phone number</label><input name="phone" inputmode="numeric" maxlength="10" placeholder="10-digit phone number" required><div class="row"><div><label>Alternate phone <span class="sub">(optional)</span></label><input name="alternate" inputmode="numeric" maxlength="10" placeholder="10-digit number"></div><div><label>Email <span class="sub">(optional)</span></label><input name="email" type="email" placeholder="name@example.com"></div></div><label>Group</label><input name="group" value="Personal" placeholder="Personal, Work, Family..."><div class="actions"><button class="btn">Save contact</button></div></form></section>
        <section id="find" class="panel lookup"><div class="panel-head"><div><h2>Find a contact</h2><p class="sub">Search by name, ID, phone, email, or group.</p></div><span class="tag">QUICK LOOKUP</span></div>
        <form method="post"><input type="hidden" name="action" value="find"><label>Search contacts</label><div class="actions" style="margin-top:0"><input name="query" placeholder="e.g. Meera, 102, or example.com" required><button class="btn">Search</button></div></form><div style="height:17px"></div><div class="panel-head" style="margin-bottom:8px"><div><h2>Update contact details</h2><p class="sub">Contact cards also have an Edit shortcut.</p></div></div>
        <form id="updateForm" method="post"><input type="hidden" name="action" value="update"><div class="row"><div><label>Contact ID</label><input name="id" inputmode="numeric" placeholder="Contact ID" required></div><div><label>Full name</label><input name="name" placeholder="Updated name" required></div></div><label>Phone number</label><input name="phone" inputmode="numeric" maxlength="10" placeholder="10-digit phone number" required><div class="row"><div><label>Alternate phone <span class="sub">(optional)</span></label><input name="alternate" inputmode="numeric" maxlength="10" placeholder="10-digit number"></div><div><label>Email <span class="sub">(optional)</span></label><input name="email" type="email" placeholder="name@example.com"></div></div><label>Group</label><input name="group" value="Personal"><div class="actions"><button class="btn secondary">Update contact</button></div></form></section>
        <section id="contacts" class="panel wide"><div class="panel-head"><div><h2>All contacts</h2><p class="sub">Click a card for full details. Search and organize your list below.</p></div><span class="tag">{COUNT} TOTAL</span></div><div class="toolbar"><input id="listSearch" placeholder="Filter contacts..." oninput="applyFilters()"><select id="groupFilter" onchange="applyFilters()">{GROUP_OPTIONS}</select><select id="sortContacts" onchange="applyFilters()"><option value="id">Sort by ID</option><option value="name">Sort by name</option></select></div><div id="contactCards" class="contact-grid">{CARDS}</div></section>
        <section id="deleted" class="panel wide"><div class="panel-head"><div><h2>Recently deleted</h2><p class="sub">Deleted records are kept for 30 days. Restore them before they are permanently removed.</p></div><span class="tag">{DELETED_COUNT} IN ARCHIVE</span></div><div class="contact-grid">{DELETED_CARDS}</div></section>
        <section id="bulk" class="panel wide"><div class="panel-head"><div><h2>Add multiple contacts</h2><p class="sub">Paste or type one contact on each line. Existing contacts are kept.</p></div><span class="tag">BULK ENTRY</span></div><p class="hint">Format: <b>ID Name Phone [AlternatePhone] [Email] [group=GroupName]</b>. Optional fields can be omitted. Names can contain spaces. Example: <code>101 Arjun Kumar 9876543210 9123456780 arjun@example.com group=Work</code></p>
        <form method="post"><input type="hidden" name="action" value="bulk"><textarea id="bulkContacts" name="contacts" rows="6" spellcheck="false" placeholder="101 Arjun Kumar 9876543210 9123456780 arjun@example.com group=Work&#10;102 Meera 9123456780 group=Family">{BULK_INPUT}</textarea><div class="actions"><button class="btn">Add contacts</button><span class="hint" style="margin:0">Up to 100 total contacts; IDs must be unique.</span></div><label>Import a text backup into the box</label><input id="backupFile" type="file" accept=".txt,text/plain"></form></section>
        </main>
        <dialog id="contactDialog"><div class="dialog-head"><div><span class="tag" id="detailGroup"></span><h2 id="detailName"></h2></div><button class="btn secondary small" type="button" onclick="document.getElementById('contactDialog').close()">Close</button></div><dl><dt>Contact ID</dt><dd id="detailId"></dd><dt>Primary phone</dt><dd id="detailPhone"></dd><dt>Alternate phone</dt><dd id="detailAlternate"></dd><dt>Email</dt><dd id="detailEmail"></dd></dl><div class="actions"><button class="btn" type="button" onclick="editContact()">Edit contact</button><form id="dialogDelete" method="post"><input type="hidden" name="action" value="delete"><input id="detailDeleteId" type="hidden" name="id"><button class="btn danger" type="submit">Delete contact</button></form></div></dialog>
        <script>
        const dialog=document.getElementById('contactDialog');
        document.querySelectorAll('.contact-card').forEach(card=>{card.addEventListener('click',event=>{if(event.target.closest('form,button'))return;showContact(card)});card.addEventListener('keydown',event=>{if(event.key==='Enter'||event.key===' '){event.preventDefault();showContact(card)}})});
        function showContact(card){document.getElementById('detailId').textContent=card.dataset.id;document.getElementById('detailName').textContent=card.dataset.name;document.getElementById('detailPhone').textContent=card.dataset.phone;document.getElementById('detailAlternate').textContent=card.dataset.alternate||'Not provided';document.getElementById('detailEmail').textContent=card.dataset.email||'Not provided';document.getElementById('detailGroup').textContent=card.dataset.group;document.getElementById('detailDeleteId').value=card.dataset.id;dialog.dataset.name=card.dataset.name;dialog.dataset.phone=card.dataset.phone;dialog.dataset.alternate=card.dataset.alternate;dialog.dataset.email=card.dataset.email;dialog.dataset.group=card.dataset.group;dialog.showModal()}
        function editContact(){const f=document.getElementById('updateForm');for(const key of ['id','name','phone','alternate','email','group'])f.elements[key].value=key==='id'?document.getElementById('detailId').textContent:dialog.dataset[key]||'';dialog.close();f.scrollIntoView({behavior:'smooth',block:'center'})}
        function applyFilters(){const grid=document.getElementById('contactCards');const q=document.getElementById('listSearch').value.toLowerCase();const group=document.getElementById('groupFilter').value;const sort=document.getElementById('sortContacts').value;const cards=[...grid.querySelectorAll('.contact-card')];cards.sort((a,b)=>sort==='name'?a.dataset.name.localeCompare(b.dataset.name):Number(a.dataset.id)-Number(b.dataset.id));cards.forEach(card=>{grid.appendChild(card);const hay=[card.dataset.id,card.dataset.name,card.dataset.phone,card.dataset.alternate,card.dataset.email,card.dataset.group].join(' ').toLowerCase();card.hidden=!(hay.includes(q)&&(group==='all'||card.dataset.group===group))})}
        function toggleTheme(){document.body.classList.toggle('dark');localStorage.setItem('addressBookTheme',document.body.classList.contains('dark')?'dark':'light')}
        if(localStorage.getItem('addressBookTheme')==='dark')document.body.classList.add('dark');
        document.getElementById('backupFile').addEventListener('change',async e=>{const file=e.target.files[0];if(file)document.getElementById('bulkContacts').value=await file.text()});
        </script></body></html>
        """;

    static String contactCard(int id, Contact c) {
        StringBuilder card = new StringBuilder();
        card.append("<article class=\"contact contact-card\" tabindex=\"0\" data-id=\"").append(id)
                .append("\" data-name=\"").append(esc(c.getName())).append("\" data-phone=\"").append(esc(c.getPhone()))
                .append("\" data-alternate=\"").append(esc(c.getAlternatePhone())).append("\" data-email=\"").append(esc(c.getEmail()))
                .append("\" data-group=\"").append(esc(c.getGroup())).append("\"><div class=av>")
                .append(esc(c.getName().substring(0, 1).toUpperCase())).append("</div><div class=contact-info><b>")
                .append(esc(c.getName())).append("</b><span>").append(esc(c.getPhone())).append("</span>");
        if (!c.getAlternatePhone().isBlank()) card.append("<small>Alt: ").append(esc(c.getAlternatePhone())).append("</small>");
        if (!c.getEmail().isBlank()) card.append("<small>").append(esc(c.getEmail())).append("</small>");
        card.append("<small>").append(esc(c.getGroup())).append(" · ID ").append(id).append("</small></div><div class=contact-tools>")
                .append("<form method=post><input type=hidden name=action value=delete><input type=hidden name=id value=\"")
                .append(id).append("\"><button class=\"btn small danger\" aria-label=\"Delete contact ").append(esc(c.getName()))
                .append("\">Delete</button></form></div></article>");
        return card.toString();
    }

    static String page(String output, String bulkInput, List<Map.Entry<Integer, Contact>> matches) {
        StringBuilder cards = new StringBuilder();
        StringBuilder deletedCards = new StringBuilder();
        TreeSet<String> groups = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        int emailCount = 0;
        Iterator<Map.Entry<Integer, Contact>> it = book.iterator(); // traverse with an iterator
        while (it.hasNext()) {
            Map.Entry<Integer, Contact> e = it.next();
            Contact c = e.getValue();
            cards.append(contactCard(e.getKey(), c));
            groups.add(c.getGroup());
            if (!c.getEmail().isBlank()) emailCount++;
        }
        for (Map.Entry<Integer, DeletedContact> entry : recentlyDeleted.entrySet()) {
            int id = entry.getKey();
            DeletedContact deleted = entry.getValue();
            Contact c = deleted.contact;
            deletedCards.append("<article class=contact><div class=av>").append(esc(c.getName().substring(0, 1).toUpperCase()))
                    .append("</div><div class=contact-info><b>").append(esc(c.getName())).append("</b><span>").append(esc(c.getPhone()))
                    .append("</span>");
            if (!c.getAlternatePhone().isBlank()) deletedCards.append("<small>Alt: ").append(esc(c.getAlternatePhone())).append("</small>");
            if (!c.getEmail().isBlank()) deletedCards.append("<small>").append(esc(c.getEmail())).append("</small>");
            deletedCards.append("<small>").append(esc(c.getGroup())).append(" · ID ").append(id).append(" · Deleted ").append(deletedDate(deleted.deletedAt))
                    .append(" · ").append(daysRemaining(deleted)).append(" days left</small></div><div class=contact-tools>")
                    .append("<form method=post><input type=hidden name=action value=restore><input type=hidden name=id value=\"")
                    .append(id).append("\"><button class=\"btn small\">Restore</button></form></div></article>");
        }
        StringBuilder resultCards = new StringBuilder();
        for (Map.Entry<Integer, Contact> match : matches) resultCards.append(contactCard(match.getKey(), match.getValue()));
        String box = output.isEmpty() ? "" : "<section class=\"result wide" + ((output.startsWith("Invalid input:") || output.startsWith("DuplicateContactException:") || output.toLowerCase(Locale.ROOT).contains("not found")) ? " error" : "") + "\"><h2>Found</h2><pre>" + esc(output) + "</pre>" + (matches.isEmpty() ? "" : "<div class=contact-grid style=\"margin-top:14px\">" + resultCards + "</div><p class=hint style=\"margin:12px 0 0\">Click a result to open its full details and edit it.</p>") + "</section>";
        StringBuilder groupOptions = new StringBuilder("<option value=all>All groups</option>");
        for (String group : groups) groupOptions.append("<option value=\"").append(esc(group)).append("\">").append(esc(group)).append("</option>");
        return PAGE.replace("{COUNT}", "" + book.size())
                .replace("{GROUP_COUNT}", "" + groups.size())
                .replace("{EMAIL_COUNT}", "" + emailCount)
                .replace("{GROUP_OPTIONS}", groupOptions)
                .replace("{CARDS}", cards.length() == 0 ? "<div class=empty>No contacts yet. Add your first record above.</div>" : cards)
                .replace("{DELETED_COUNT}", "" + recentlyDeleted.size())
                .replace("{DELETED_CARDS}", deletedCards.length() == 0 ? "<div class=empty>The archive is empty. Deleted contacts will appear here for 30 days.</div>" : deletedCards)
                .replace("{BULK_INPUT}", esc(bulkInput))
                .replace("{OUTPUT}", box);
    }

    static void handle(HttpExchange x) throws IOException {
        purgeExpired();
        if (x.getRequestURI().getPath().equals("/backup")) {
            byte[] backup = backupText().getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            x.getResponseHeaders().set("Content-Disposition", "attachment; filename=address-book-backup.txt");
            x.sendResponseHeaders(200, backup.length);
            x.getResponseBody().write(backup);
            x.close();
            return;
        }
        Map<String, String> form = new HashMap<>();
        for (String pair : new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) form.put(kv[0], URLDecoder.decode(kv[1], StandardCharsets.UTF_8).trim());
        }
        String output = "";
        List<Map.Entry<Integer, Contact>> matches = new ArrayList<>();
        String action = form.getOrDefault("action", "");
        try {
            switch (action) {
                case "add" -> {
                    addTo(book, positive(form.getOrDefault("id", "")),
                            new Contact(form.getOrDefault("name", ""), form.getOrDefault("phone", ""),
                                    form.getOrDefault("alternate", ""), form.getOrDefault("email", ""), form.getOrDefault("group", "Personal")));
                    output = "Contact saved.";
                }
                case "find" -> {
                    String query = form.getOrDefault("query", "");
                    matches = searchContacts(query);
                    output = matches.isEmpty() ? "No contacts found for “" + query + "”." : "Found " + matches.size()
                            + (matches.size() == 1 ? " contact" : " contacts") + " matching “" + query + "”.";
                }
                case "update" -> {
                    int id = positive(form.getOrDefault("id", ""));
                    book.update(id, new Contact(form.getOrDefault("name", ""), form.getOrDefault("phone", ""),
                            form.getOrDefault("alternate", ""), form.getOrDefault("email", ""), form.getOrDefault("group", "Personal")));
                    output = "Contact ID " + id + " updated.";
                }
                case "bulk" -> output = addMultiple(form.getOrDefault("contacts", ""));
                case "delete" -> {
                    int id = positive(form.getOrDefault("id", ""));
                    Contact removed = book.get(id);
                    if (removed == null) output = "Contact ID " + id + " not found.";
                    else {
                        book.remove(id);
                        recentlyDeleted.put(id, new DeletedContact(removed, System.currentTimeMillis()));
                        saveDeleted();
                        output = "Contact ID " + id + " moved to Recently deleted. It will be kept for 30 days.";
                    }
                }
                case "restore" -> {
                    int id = positive(form.getOrDefault("id", ""));
                    DeletedContact deleted = recentlyDeleted.get(id);
                    if (deleted == null) output = "Archived contact ID " + id + " not found.";
                    else {
                        if (book.size() >= 100) throw new IllegalArgumentException("The limit is 100 contacts.");
                        book.add(id, deleted.contact);
                        recentlyDeleted.remove(id);
                        saveDeleted();
                        output = "Contact ID " + id + " restored.";
                    }
                }
                case "run" -> output = process(form.getOrDefault("input", ""));
                default -> { }
            }
            if (Set.of("add", "update", "bulk", "delete", "restore", "run").contains(action)) saveContacts();
        } catch (DuplicateContactException e) {
            output = "DuplicateContactException: " + e.getMessage();
        } catch (IllegalArgumentException e) {
            output = "Invalid input: " + e.getMessage();
        }
        byte[] body = page(output, form.getOrDefault("contacts", ""), matches).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        x.sendResponseHeaders(200, body.length);
        x.getResponseBody().write(body);
        x.close();
    }

    public static void main(String[] args) throws Exception {
        loadContacts();
        loadDeleted();
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 8090), 0);
        server.createContext("/", App::handle);
        server.start();
        System.out.println("Open http://localhost:8090  (press Ctrl+C to stop)");
        try { java.awt.Desktop.getDesktop().browse(URI.create("http://localhost:8090")); }
        catch (Exception | Error e) { /* open the address by hand */ }
    }
}
