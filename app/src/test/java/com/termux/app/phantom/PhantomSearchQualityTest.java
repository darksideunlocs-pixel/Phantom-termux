package com.termux.app.phantom;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class PhantomSearchQualityTest {

    @Test
    public void titleMatchesRankAboveSnippetOnlyMatches() {
        PhantomSearchResult titleMatch = new PhantomSearchResult(
                "Phantom Search Android provider manager",
                "https://example.com/a",
                "Search utility",
                "Provider A");
        PhantomSearchResult snippetMatch = new PhantomSearchResult(
                "Android utilities",
                "https://example.com/b",
                "Phantom Search provider manager details",
                "Provider B");

        Assert.assertTrue(
                PhantomSearchEngine.relevanceScore(titleMatch, "phantom search provider")
                        > PhantomSearchEngine.relevanceScore(snippetMatch, "phantom search provider"));
    }

    @Test
    public void canonicalUrlDropsTrackingAndFragmentButKeepsFunctionalQuery() {
        String actual = PhantomSearchEngine.canonicalUrl(
                "HTTPS://Example.COM:443/search/?b=2&utm_source=newsletter&a=1#results");

        Assert.assertEquals("https://example.com/search?a=1&b=2", actual);
    }

    @Test
    public void canonicalUrlPreservesFunctionalReferenceParameters() {
        String actual = PhantomSearchEngine.canonicalUrl(
                "https://example.com/item?id=42&ref=campaign&source=partner&utm_medium=email");

        Assert.assertEquals("https://example.com/item?id=42&ref=campaign&source=partner", actual);
    }

    @Test
    public void canonicalUrlKeepsFunctionalSourceAndReferenceValuesWhileDroppingClickIds() {
        String actual = PhantomSearchEngine.canonicalUrl(
                "https://example.com/article?source=journal&ref=related&gclid=tracking123#top");

        Assert.assertEquals("https://example.com/article?ref=related&source=journal", actual);
    }
}
