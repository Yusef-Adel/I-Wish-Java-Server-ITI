package iti.iwish.server.features.gifts;

import java.util.List;

public record Gift(String id,String wishItemId,String wishName,String recipientId,String completedAt,
                   List<Contributor> contributors,String videoStatus,Video video,boolean canUploadVideo) {
    public record Contributor(String id,String username,String displayName) {}
    public record Video(String id,String url,String contentType,long byteSize,int durationSeconds) {}
}
