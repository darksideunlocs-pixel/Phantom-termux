package com.termux.app.phantom;

import android.content.Context;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class PhantomSearchProviderManagerTest {
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("phantom_custom_search_providers", 0).edit().clear().commit();
        context.getSharedPreferences("phantom_custom_search_health", 0).edit().clear().commit();
    }

    @Test public void editReplacesEndpointAndFormatWithoutChangingEnabledState() {
        PhantomSearchProviderManager.add(context, "Example Search",
                "https://search.example/api?q={query}", "json");
        PhantomSearchProviderManager.setEnabled(context, "Example Search", false);

        PhantomSearchProviderManager.edit(context, "Example Search", "Example RSS",
                "https://feeds.example/search?q={query}", "rss");

        java.util.List<PhantomSearchProviderManager.Provider> providers =
                PhantomSearchProviderManager.list(context);
        Assert.assertEquals(1, providers.size());
        Assert.assertEquals("Example RSS", providers.get(0).name);
        Assert.assertEquals("https://feeds.example/search?q={query}", providers.get(0).template);
        Assert.assertEquals("rss", providers.get(0).format);
        Assert.assertFalse(providers.get(0).enabled);
    }

    @Test public void editRejectsPrivateOrNonHttpsEndpoint() {
        PhantomSearchProviderManager.add(context, "Example Search",
                "https://search.example/api?q={query}", "json");
        try {
            PhantomSearchProviderManager.edit(context, "Example Search", "Example Search",
                    "http://127.0.0.1/search?q={query}", "json");
            Assert.fail("Expected unsafe endpoint rejection");
        } catch (IllegalArgumentException expected) {
            Assert.assertTrue(expected.getMessage().contains("HTTPS"));
        }
        Assert.assertEquals("https://search.example/api?q={query}",
                PhantomSearchProviderManager.list(context).get(0).template);
    }

    @Test public void editRejectsDuplicateProviderNames() {
        PhantomSearchProviderManager.add(context, "Provider One",
                "https://one.example/search?q={query}", "json");
        PhantomSearchProviderManager.add(context, "Provider Two",
                "https://two.example/search?q={query}", "json");
        try {
            PhantomSearchProviderManager.edit(context, "Provider One", "Provider Two",
                    "https://one.example/new?q={query}", "json");
            Assert.fail("Expected duplicate name rejection");
        } catch (IllegalArgumentException expected) {
            Assert.assertTrue(expected.getMessage().contains("already exists"));
        }
        Assert.assertEquals("Provider One", PhantomSearchProviderManager.list(context).get(0).name);
    }

    @Test public void editFailsClearlyWhenProviderWasRemoved() {
        try {
            PhantomSearchProviderManager.edit(context, "Missing Provider", "Renamed",
                    "https://search.example/api?q={query}", "json");
            Assert.fail("Expected missing provider rejection");
        } catch (IllegalArgumentException expected) {
            Assert.assertTrue(expected.getMessage().contains("no longer exists"));
        }
    }
}
