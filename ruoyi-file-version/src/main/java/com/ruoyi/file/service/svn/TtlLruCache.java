package com.ruoyi.file.service.svn;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 带 TTL 的简单 LRU 缓存。
 * <p>
 * 体积小、无外部依赖；整体加锁，调用频率远低于锁开销。
 */
public class TtlLruCache<K, V>
{
    private final int maxSize;

    private final Map<K, Node<V>> map;

    public TtlLruCache(int maxSize)
    {
        this.maxSize = Math.max(16, maxSize);
        this.map = new LinkedHashMap<K, Node<V>>(64, 0.75f, true)
        {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<K, Node<V>> eldest)
            {
                return size() > TtlLruCache.this.maxSize;
            }
        };
    }

    /**
     * 取缓存；过期或未命中时调用 loader 取值并写入。
     * <p>
     * loader 返回 null 时不缓存，避免把失败结果留住。
     */
    public synchronized V get(K key, long ttlMs, Supplier<V> loader)
    {
        Node<V> n = map.get(key);
        long now = System.currentTimeMillis();
        if (n != null && now - n.at < ttlMs)
        {
            return n.value;
        }
        V v = loader.get();
        if (v != null)
        {
            map.put(key, new Node<>(v, now));
        }
        else
        {
            map.remove(key);
        }
        return v;
    }

    public synchronized void put(K key, V value)
    {
        map.put(key, new Node<>(value, System.currentTimeMillis()));
    }

    public synchronized void clear()
    {
        map.clear();
    }

    public synchronized int size()
    {
        return map.size();
    }

    private static final class Node<V>
    {
        private final V value;

        private final long at;

        private Node(V value, long at)
        {
            this.value = value;
            this.at = at;
        }
    }
}
