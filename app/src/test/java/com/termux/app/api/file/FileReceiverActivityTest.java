package com.termux.app.api.file;

import org.junit.Assert;
import org.junit.Test;

public class FileReceiverActivityTest {

    @Test
    public void testIsSharedTextAnUrl() {
        Assert.assertTrue(SharedTextUrlClassifier.isUrl("http://example.com"));
        Assert.assertTrue(SharedTextUrlClassifier.isUrl("https://example.com"));
        Assert.assertTrue(SharedTextUrlClassifier.isUrl("https://example.com/path/parameter=foo"));
        Assert.assertTrue(SharedTextUrlClassifier.isUrl("example.com/path"));
        Assert.assertTrue(SharedTextUrlClassifier.isUrl("magnet:?xt=urn:btih:d540fc48eb12f2833163eed6421d449dd8f1ce1f&dn=Ubuntu+desktop"));

        Assert.assertFalse(SharedTextUrlClassifier.isUrl("a test with example.com"));
        Assert.assertFalse(SharedTextUrlClassifier.isUrl(""));
        Assert.assertFalse(SharedTextUrlClassifier.isUrl(null));
        Assert.assertFalse(SharedTextUrlClassifier.isUrl("javascript:alert(1)"));
        Assert.assertFalse(SharedTextUrlClassifier.isUrl("https://"));
    }
}
