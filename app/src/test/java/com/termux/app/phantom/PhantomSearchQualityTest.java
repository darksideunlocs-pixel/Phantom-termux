package com.termux.app.phantom;

import android.content.Context;
import org.robolectric.RuntimeEnvironment;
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

    @Test
    public void exactAndEarlyTitlePhraseRanksAbovePartialTitle() {
        PhantomSearchResult exact = new PhantomSearchResult(
                "Open source Android search provider manager",
                "https://example.com/exact", "A full-featured tool", "Provider A");
        PhantomSearchResult partial = new PhantomSearchResult(
                "Android tools", "https://example.com/partial",
                "Open source search provider manager for Android", "Provider B");
        Assert.assertTrue(PhantomSearchEngine.relevanceScore(exact, "open source android search")
                > PhantomSearchEngine.relevanceScore(partial, "open source android search"));
    }

    @Test
    public void titleTermCoverageOutranksSnippetOnlyCoverage() {
        PhantomSearchResult broadTitle = new PhantomSearchResult(
                "Free search providers and ranking", "https://example.com/title",
                "A software project", "Provider A");
        PhantomSearchResult snippetOnly = new PhantomSearchResult(
                "General web resources", "https://example.com/snippet",
                "Free search providers and ranking techniques", "Provider B");
        Assert.assertTrue(PhantomSearchEngine.relevanceScore(broadTitle, "free search providers")
                > PhantomSearchEngine.relevanceScore(snippetOnly, "free search providers"));
    }

    @Test
    public void unrelatedGenericLandingPageIsPenalized() {
        PhantomSearchResult relevant = new PhantomSearchResult(
                "Phantom Search provider ranking guide", "https://example.com/guide",
                "Search relevance and ranking", "Provider A");
        PhantomSearchResult generic = new PhantomSearchResult(
                "Welcome", "https://example.com/welcome",
                "A generic landing page", "Provider B");
        Assert.assertTrue(PhantomSearchEngine.relevanceScore(relevant, "phantom search ranking")
                > PhantomSearchEngine.relevanceScore(generic, "phantom search ranking"));
    }

    @Test
    public void healthReportIncludesAllTenBuiltInProviders() {
        Context context = RuntimeEnvironment.getApplication();
        String report = PhantomSearchEngine.healthReport(context);
        String[] providers = {
            "DuckDuckGo", "Bing RSS", "Google News RSS", "GDELT", "Wikipedia",
            "OpenAlex", "Crossref", "Internet Archive", "arXiv", "PubMed"
        };
        for (String provider : providers) {
            Assert.assertTrue("Missing provider in health report: " + provider,
                    report.contains(provider + ":"));
        }
    }

}
