package iti.iwish.server.features.gifts;

import iti.iwish.server.common.http.ApiException;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class GiftsStorageTest {
    @TempDir Path root;
    @Test void rejectsPathsSymlinksMissingAndChangedBytes()throws Exception {
        var service=new GiftsService(new GiftsRepository(),root.resolve("media"));
        assertThrows(ApiException.class,()->service.mediaPath(new GiftsRepository.StoredVideo(1,"../private.mp4",1,1)));
        String name="a".repeat(32)+".mp4";
        assertThrows(ApiException.class,()->service.mediaPath(new GiftsRepository.StoredVideo(1,name,1,1)));
        Path outside=root.resolve("private.mp4");Files.write(outside,new byte[]{1});
        Files.createSymbolicLink(root.resolve("media").resolve(name),outside);
        assertThrows(ApiException.class,()->service.mediaPath(new GiftsRepository.StoredVideo(1,name,1,1)));
        Files.delete(root.resolve("media").resolve(name));Files.write(root.resolve("media").resolve(name),new byte[]{1,2});
        assertThrows(ApiException.class,()->service.mediaPath(new GiftsRepository.StoredVideo(1,name,1,1)));
    }
}
