package com.moagonggu.backend.storage;
import org.junit.jupiter.api.*;
import java.util.*;
import java.io.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ImageServiceTests {
    ImageUploadRepository repository=mock(ImageUploadRepository.class);
    SupabaseStorage storage=mock(SupabaseStorage.class);
    ImageService service=new ImageService(repository,storage);
    UUID owner=UUID.randomUUID();
    byte[] png() throws Exception {
        var bytes=new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB),"png",bytes); return bytes.toByteArray();
    }
    @Test void decodesRealFormatsAndRejectsSpoofedOversizedAndBrokenFiles() throws Exception {
        assertEquals("png",ImageFiles.validate(png()).extension());
        var jpeg=new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB),"jpg",jpeg);
        assertEquals("jpg",ImageFiles.validate(jpeg.toByteArray()).extension());
        try(var webp=getClass().getResourceAsStream("/images/pixel.webp")) { assertEquals("webp",ImageFiles.validate(webp.readAllBytes()).extension()); }
        for(byte[] bytes:List.of(new byte[0],new byte[5*1024*1024+1],"<svg>fake.png</svg>".getBytes(),new byte[]{(byte)255,(byte)216,(byte)255,0}))
            assertThrows(org.springframework.web.server.ResponseStatusException.class,() -> ImageFiles.validate(bytes));
        byte[] broken=Arrays.copyOf(png(),12);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,() -> ImageFiles.validate(broken));
    }
    @Test void ownerAndSingleGroupAttachmentAreEnforced() {
        UUID id=UUID.randomUUID(),group=UUID.randomUUID();
        ImageUpload image=new ImageUpload(id,owner,"safe.png","https://example.com/image.png");
        when(repository.lockById(id)).thenReturn(Optional.of(image));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,() -> service.attach(id,UUID.randomUUID(),group));
        assertEquals(image.getPublicUrl(),service.attach(id,owner,group));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,() -> service.attach(id,owner,UUID.randomUUID()));
        assertEquals(image.getPublicUrl(),service.attach(id,owner,group));
        service.cleanup(id); verifyNoInteractions(storage);
    }
    @Test void storageFailureCompensatesAndRetainsDurableRecordWhenCleanupFails() throws Exception {
        when(repository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(storage.publicUrl(any())).thenReturn("https://example.com/image.png");
        doThrow(new IllegalStateException("unavailable")).when(storage).upload(any(),any(),any());
        assertThrows(IllegalStateException.class,() -> service.upload(owner,png()));
        verify(storage).delete(any()); verify(repository).delete(any());
        reset(repository,storage);
        when(repository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(storage.publicUrl(any())).thenReturn("https://example.com/image.png");
        doThrow(new IllegalStateException()).when(storage).upload(any(),any(),any());
        doThrow(new IllegalStateException()).when(storage).delete(any());
        assertThrows(IllegalStateException.class,() -> service.upload(owner,png()));
        verify(repository).saveAndFlush(any()); verify(repository,never()).delete(any());
    }
    @Test void successfulUploadUsesGeneratedOwnerPathAndServerDetectedMime() throws Exception {
        when(repository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(storage.publicUrl(any())).thenReturn("https://example.com/image.png");
        ImageUpload image=service.upload(owner,png());
        assertTrue(image.getObjectKey().matches(owner+"/[a-f0-9-]{36}\\.png"));
        verify(storage).upload(eq(image.getObjectKey()),any(),eq("image/png"));
    }
    @Test void missingConfigurationAndUnsafeKeysAreRejectedWithoutNetwork() {
        SupabaseStorage disabled=new SupabaseStorage("","","group-buy-images");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,() -> disabled.publicUrl("../secret"));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,() -> disabled.publicUrl(owner+"/"+UUID.randomUUID()+".png"));
    }
    @Test void databaseReservationFailureNeverStartsRemoteUpload() throws Exception {
        when(storage.publicUrl(any())).thenReturn("https://example.com/image.png");
        when(repository.saveAndFlush(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("database unavailable"));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,() -> service.upload(owner,png()));
        verify(storage,never()).upload(any(),any(),any());
    }
}
