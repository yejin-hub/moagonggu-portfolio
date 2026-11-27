package com.moagonggu.backend.storage;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(
    classes = SupabaseStorageContextTests.StorageContext.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
class SupabaseStorageContextTests {
    @Autowired
    private SupabaseStorage storage;

    @Test
    void createsStorageBeanFromApplicationContext() {
        assertNotNull(storage);
    }

    @Configuration(proxyBeanMethods = false)
    @Import(SupabaseStorage.class)
    static class StorageContext {
    }
}
