package iti.iwish.server.features.gifts;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public class GiftsService {
    public static final long MAX_VIDEO_BYTES=20L*1024*1024;
    private final GiftsRepository repository;
    private final Path configuredDirectory;
    public GiftsService(){this(new GiftsRepository(),Path.of(System.getenv().getOrDefault("IWISH_MEDIA_DIR","data/media")));}
    public GiftsService(GiftsRepository repository,Path directory){this.repository=repository;this.configuredDirectory=directory.toAbsolutePath().normalize();}
    public Gift find(long user,long gift)throws SQLException{return repository.find(user,gift);}
    public Gift upload(long user,long gift,InputStream body)throws SQLException,IOException {
        repository.requireUpload(user,gift);
        Path directory=directory();
        cleanupOrphans(directory);
        Path temp=Files.createTempFile(directory,"upload-",".part");
        String key=UUID.randomUUID().toString().replace("-","")+".mp4";
        Path target=directory.resolve(key);
        boolean installed=false;
        try {
            long size=copyBounded(body,temp);
            int duration=Mp4Validator.validate(temp);
            Database.transaction(db->{
                var access=repository.access(db,user,gift,true);GiftsRepository.checkUpload(access);
                repository.attach(db,user,gift,key,size,duration);
                try{Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE);}
                catch(IOException failure){throw new StorageFailure(failure);}
                return null;
            });
            installed=true;
            return repository.find(user,gift);
        } catch(SQLException|RuntimeException failure) {
            // A failed commit acknowledgement is ambiguous: retain bytes if metadata may have committed.
            try{installed=repository.isReferenced(key);}catch(SQLException unavailable){installed=true;}
            if(failure instanceof StorageFailure storage)throw storage.cause;
            throw failure;
        } finally {
            Files.deleteIfExists(temp);
            if(!installed)Files.deleteIfExists(target);
        }
    }
    public GiftsRepository.StoredVideo authorizedMedia(long user,long media)throws SQLException{return repository.authorizedMedia(user,media);}
    public Path mediaPath(GiftsRepository.StoredVideo media)throws IOException {
        if(!media.storageKey().matches("[a-f0-9]{32}\\.mp4"))throw unavailable();
        Path path=directory().resolve(media.storageKey());
        if(Files.isSymbolicLink(path)||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)!=media.byteSize())throw unavailable();
        return path;
    }
    private Path directory()throws IOException {
        Files.createDirectories(configuredDirectory);
        return configuredDirectory.toRealPath();
    }
    private long copyBounded(InputStream input,Path output)throws IOException {
        try(var out=Files.newOutputStream(output,StandardOpenOption.TRUNCATE_EXISTING)) {
            byte[] buffer=new byte[8192];long total=0;int count;
            while((count=input.read(buffer))!=-1) {
                total+=count;if(total>MAX_VIDEO_BYTES)throw new ApiException(413,"PAYLOAD_TOO_LARGE","Video exceeds 20 MiB.");
                out.write(buffer,0,count);
            }
            if(total==0)throw new ApiException(400,"INVALID_VIDEO","Choose a nonempty MP4 video.");
            return total;
        }
    }
    private void cleanupOrphans(Path directory)throws IOException,SQLException {
        Instant cutoff=Instant.now().minus(Duration.ofDays(1));
        try(var paths=Files.list(directory)) {
            var iterator=paths.iterator();
            while(iterator.hasNext()) {
                Path path=iterator.next();
                String name=path.getFileName().toString();
                if(Files.isSymbolicLink(path)||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)
                        ||Files.getLastModifiedTime(path,LinkOption.NOFOLLOW_LINKS).toInstant().isAfter(cutoff))continue;
                if(name.matches("[a-f0-9]{32}\\.mp4")&&!repository.isReferenced(name))Files.deleteIfExists(path);
                else if(name.matches("upload-.*\\.part"))Files.deleteIfExists(path);
            }
        }
    }
    private static ApiException unavailable(){return new ApiException(503,"MEDIA_UNAVAILABLE","The greeting video is temporarily unavailable. Try again later.");}
    private static class StorageFailure extends RuntimeException {
        private final IOException cause;
        StorageFailure(IOException cause){super("Video storage failed");this.cause=cause;}
    }
}
