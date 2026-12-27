package dev.achievement.app.service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.net.URI;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AppUpdateTest {
    private static final String HASH="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String MANIFEST="product=personal-achievement-system\nversion=1.10.0\nsize=3\nsha256="+HASH;
    private static InputStream stream(String s){return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));}

    @Test void onlyOffersNewerStableVersions(){
        assertTrue(AppUpdate.newer("0.20.0","0.9.0"));
        assertFalse(AppUpdate.newer("1.0.0","1.0.0"));
        assertFalse(AppUpdate.newer("0.20.8","1.0.0"));
        assertFalse(AppUpdate.VERSION.contains("SNAPSHOT"));
    }
    @Test void validatesManifestBeforeDownload() throws Exception {
        assertEquals(HASH,AppUpdate.parse(stream(MANIFEST)).sha256());
        for(var invalid:List.of(MANIFEST.replace("1.10.0","../x"),MANIFEST.replace("size=3","size=-1"),
                MANIFEST.replace(HASH,"abc"),MANIFEST.replace("personal-achievement-system","other"),"x".repeat(4097)))
            assertThrows(IOException.class,()->AppUpdate.parse(stream(invalid)));
    }
    @Test void acceptsOnlyTrustedHttpsRedirects(){
        assertTrue(AppUpdate.trusted(URI.create("https://release-assets.githubusercontent.com/download")));
        for(String uri:List.of("http://github.com/a","https://github.com.example.com/a","https://github.com:999/a","https://abc@github.com/a"))
            assertFalse(AppUpdate.trusted(URI.create(uri)));
    }
    @Test void publishesOnlyVerifiedFiles(@TempDir Path dir) throws Exception {
        var r=AppUpdate.parse(stream(MANIFEST));
        var path=AppUpdate.save(stream("abc"),r,dir,p->{});
        for(String bad:List.of("a","abcdef","abd"))
            assertThrows(IOException.class,()->AppUpdate.save(stream(bad),r,dir,p->{}));
        assertEquals("abc",Files.readString(path));
        try(var files=Files.list(dir)){assertEquals(List.of(path),files.toList());}
    }
}
