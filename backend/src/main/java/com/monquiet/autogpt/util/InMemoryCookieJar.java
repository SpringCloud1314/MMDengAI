package com.monquiet.autogpt.util;

import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.HttpUrl;

import java.util.*;

public class InMemoryCookieJar implements CookieJar {

    private final Map<String, List<Cookie>> store = new HashMap<>();

    @Override
    public synchronized void saveFromResponse(HttpUrl url, List<Cookie> cookies) {
        if (cookies == null || cookies.isEmpty()) {
            return;
        }
        String host = url.host();
        List<Cookie> existing = new ArrayList<>(store.getOrDefault(host, Collections.emptyList()));
        for (Cookie cookie : cookies) {
            existing.removeIf(c -> c.name().equals(cookie.name()) && c.domain().equals(cookie.domain())
                    && c.path().equals(cookie.path()));
            existing.add(cookie);
        }
        store.put(host, existing);
    }

    @Override
    public synchronized List<Cookie> loadForRequest(HttpUrl url) {
        List<Cookie> result = new ArrayList<>();
        for (Map.Entry<String, List<Cookie>> entry : store.entrySet()) {
            for (Cookie cookie : entry.getValue()) {
                if (cookie.matches(url)) {
                    result.add(cookie);
                }
            }
        }
        return result;
    }

    public synchronized String getCookieValue(String name, String host) {
        if (name == null || host == null) {
            return null;
        }
        HttpUrl url = HttpUrl.parse("https://" + host + "/");
        if (url == null) {
            return null;
        }
        List<Cookie> cookies = loadForRequest(url);
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.name())) {
                return cookie.value();
            }
        }
        return null;
    }

    public synchronized List<String> getCookieNames(String host) {
        if (host == null) {
            return Collections.emptyList();
        }
        HttpUrl url = HttpUrl.parse("https://" + host + "/");
        if (url == null) {
            return Collections.emptyList();
        }
        List<Cookie> cookies = loadForRequest(url);
        List<String> names = new ArrayList<>();
        for (Cookie cookie : cookies) {
            names.add(cookie.name());
        }
        return names;
    }
}
