package com.hengbao.file.service.svn;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * 按最近访问顺序淘汰缓存条目，并按调用方提供的有效期刷新条目。
 * @tparam K 缓存键类型
 * @tparam V 缓存值类型
 * @author pigzhu
 */
public class TtlLruCache<K, V>
{
    private final int maxSize;

    private final LinkedHashMap<K, Node<V>> map = new LinkedHashMap<>(64, 0.75f, true);

    private final Map<K, CompletableFuture<V>> inFlight = new HashMap<>();

    /**
     * 创建按访问顺序淘汰的缓存，容量下限为 16。
     * @param maxSize 请求的最大缓存条数
     */
    public TtlLruCache(int maxSize)
    {
        this.maxSize = Math.max(16, maxSize);
    }

    /**
     * 返回有效缓存，同一个键的并发请求共享加载结果。
     * @param key 缓存键
     * @param ttlMs 条目有效期，单位为毫秒
     * @param loader 缺失或过期时提供数据的回调
     * @return 命中的缓存值或加载结果，加载不到时为 null
     */
    public V get(K key, long ttlMs, Supplier<V> loader)
    {
        CompletableFuture<V> loading;
        boolean startsLoad;
        long now;
        synchronized (this)
        {
            Node<V> node = map.get(key);
            now = System.currentTimeMillis();
            if (node != null && now - node.at() < ttlMs)
            {
                return node.value();
            }
            loading = inFlight.get(key);
            startsLoad = loading == null;
            if (startsLoad)
            {
                loading = new CompletableFuture<>();
                inFlight.put(key, loading);
            }
        }
        if (!startsLoad)
        {
            try
            {
                return loading.join();
            }
            catch (CompletionException e)
            {
                switch (e.getCause())
                {
                    case RuntimeException cause -> throw cause;
                    case Error cause -> throw cause;
                    case null, default -> throw e;
                }
            }
        }
        try
        {
            V value = loader.get();
            synchronized (this)
            {
                if (inFlight.get(key) == loading)
                {
                    if (value == null)
                    {
                        map.remove(key);
                    }
                    else
                    {
                        putAt(key, value, now);
                    }
                }
            }
            loading.complete(value);
            return value;
        }
        catch (RuntimeException | Error e)
        {
            loading.completeExceptionally(e);
            throw e;
        }
        finally
        {
            synchronized (this)
            {
                inFlight.remove(key, loading);
            }
        }
    }

    /**
     * 写入缓存值并重置条目时间。
     * @param key 缓存键
     * @param value 待缓存的值
     */
    public synchronized void put(K key, V value)
    {
        inFlight.remove(key);
        putAt(key, value, System.currentTimeMillis());
    }

    /**
     * 在持有缓存锁时写入条目，并淘汰超出容量的最久未访问条目。
     * @param key 缓存键
     * @param value 待缓存的值
     * @param at 条目时间戳
     */
    private void putAt(K key, V value, long at)
    {
        map.put(key, new Node<>(value, at));
        if (map.size() > maxSize)
        {
            map.pollFirstEntry();
        }
    }

    /**
     * 清除所有缓存条目。
     */
    public synchronized void clear()
    {
        map.clear();
        inFlight.clear();
    }

    /**
     * 读取当前缓存条数。
     * @return 缓存中保留的条目数
     */
    public synchronized int size()
    {
        return map.size();
    }

    /**
     * 保存缓存值及其写入时间。
     * @tparam V 缓存值类型
     * @author pigzhu
     */
    private record Node<V>(V value, long at) {}
}
