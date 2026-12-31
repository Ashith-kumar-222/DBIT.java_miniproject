package p1;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public class KeyValueStore<K, V> 
{
    private final Map<K, V> records = new LinkedHashMap<>();

    public void add(K key, V value) throws DuplicateContactException 
    {
        if (records.containsKey(key)) 
        {
            throw new DuplicateContactException("Contact ID " + key + " already exists.");
        }
        records.put(key, value);
    }

    public V get(K key) 
    {
        return records.get(key);
    }

    public V remove(K key) 
    {
        return records.remove(key);
    }

    public int size() 
    {
        return records.size();
    }

    public Iterator<Map.Entry<K, V>> iterator() 
    {
        return records.entrySet().iterator();
    }
}
