package iti.iwish.server.features.gifts;

import iti.iwish.server.common.database.Database;
import iti.iwish.server.common.http.ApiException;
import java.sql.*;
import java.util.ArrayList;

public class GiftsRepository {
    public record Access(long giftId,long ownerId,Long videoId,boolean contributor) {}
    public record StoredVideo(long id,String storageKey,long byteSize,int durationSeconds) {}
    public Gift find(long user,long gift) throws SQLException {
        try(var db=Database.openConnection()) {
            var access=access(db,user,gift,false);
            try(var q=db.prepareStatement("""
                    SELECT g.wish_item_id,g.completed_at,c.name FROM gift_completions g
                    JOIN wish_items wi ON wi.id=g.wish_item_id JOIN catalog_items c ON c.id=wi.catalog_item_id WHERE g.id=?
                    """)) {
                q.setLong(1,gift);
                try(var rows=q.executeQuery()) {
                    if(!rows.next())throw missing();
                    var contributors=new ArrayList<Gift.Contributor>();
                    try(var people=db.prepareStatement("""
                            SELECT DISTINCT u.id,u.username,u.display_name FROM contributions c
                            JOIN contribution_requests r ON r.id=c.request_id JOIN users u ON u.id=r.contributor_id
                            JOIN gift_completions g ON g.wish_item_id=c.wish_item_id WHERE g.id=? ORDER BY u.id
                            """)) {
                        people.setLong(1,gift);
                        try(var p=people.executeQuery()) {while(p.next()) contributors.add(new Gift.Contributor(p.getString(1),p.getString(2),p.getString(3)));}
                    }
                    Gift.Video video=null;
                    if(access.videoId()!=null) {
                        var stored=stored(db,access.videoId());
                        video=new Gift.Video(Long.toString(stored.id()),"/api/media/"+stored.id(),"video/mp4",stored.byteSize(),stored.durationSeconds());
                    }
                    return new Gift(Long.toString(gift),rows.getString(1),rows.getString(3),Long.toString(access.ownerId()),
                            rows.getTimestamp(2).toInstant().toString(),contributors,video==null?"PENDING":"READY",video,
                            access.contributor()&&video==null);
                }
            }
        }
    }
    public Access access(Connection db,long user,long gift,boolean lock) throws SQLException {
        try(var q=db.prepareStatement("""
                SELECT g.id,w.owner_id,g.video_media_id,
                EXISTS(SELECT 1 FROM contributions c JOIN contribution_requests r ON r.id=c.request_id
                       WHERE c.wish_item_id=g.wish_item_id AND r.contributor_id=?) contributor
                FROM gift_completions g JOIN wish_items wi ON wi.id=g.wish_item_id
                JOIN wishlists w ON w.id=wi.wishlist_id WHERE g.id=?
                """+(lock?" FOR UPDATE":""))) {
            q.setLong(1,user);q.setLong(2,gift);
            try(var rows=q.executeQuery()) {
                if(!rows.next()||(rows.getLong(2)!=user&&!rows.getBoolean(4)))throw missing();
                long video=rows.getLong(3);Long videoId=rows.wasNull()?null:video;
                return new Access(rows.getLong(1),rows.getLong(2),videoId,rows.getBoolean(4));
            }
        }
    }
    public Access requireUpload(long user,long gift) throws SQLException {
        try(var db=Database.openConnection()) {
            var access=access(db,user,gift,false);checkUpload(access);return access;
        }
    }
    public static void checkUpload(Access access) {
        if(!access.contributor())throw new ApiException(403,"FORBIDDEN","Only a contributing friend can add the greeting video.");
        if(access.videoId()!=null)throw new ApiException(409,"VIDEO_ALREADY_SET","This gift already has a video.");
    }
    public void attach(Connection db,long user,long gift,String key,long size,int duration) throws SQLException {
        var access=access(db,user,gift,true);checkUpload(access);
        long id;
        try(var q=db.prepareStatement("INSERT INTO media_assets(uploaded_by,storage_key,content_type,byte_size,duration_seconds) VALUES (?,?,'video/mp4',?,?)",Statement.RETURN_GENERATED_KEYS)) {
            q.setLong(1,user);q.setString(2,key);q.setLong(3,size);q.setInt(4,duration);q.executeUpdate();
            try(var keys=q.getGeneratedKeys()){if(!keys.next())throw new SQLException("Missing generated media id");id=keys.getLong(1);}
        }
        try(var q=db.prepareStatement("UPDATE gift_completions SET video_media_id=? WHERE id=? AND video_media_id IS NULL")) {
            q.setLong(1,id);q.setLong(2,gift);if(q.executeUpdate()!=1)throw new SQLException("Gift video attachment conflict");
        }
    }
    public StoredVideo authorizedMedia(long user,long media) throws SQLException {
        try(var db=Database.openConnection();var q=db.prepareStatement("SELECT id FROM gift_completions WHERE video_media_id=?")) {
            q.setLong(1,media);
            try(var rows=q.executeQuery()){if(!rows.next())throw missing();access(db,user,rows.getLong(1),false);}
            return stored(db,media);
        }
    }
    public boolean isReferenced(String key) throws SQLException {
        try(var db=Database.openConnection();var q=db.prepareStatement("SELECT id FROM media_assets WHERE storage_key=?")) {
            q.setString(1,key);try(var rows=q.executeQuery()){return rows.next();}
        }
    }
    private StoredVideo stored(Connection db,long media) throws SQLException {
        try(var q=db.prepareStatement("SELECT storage_key,byte_size,duration_seconds FROM media_assets WHERE id=?")) {
            q.setLong(1,media);
            try(var rows=q.executeQuery()){if(!rows.next())throw missing();return new StoredVideo(media,rows.getString(1),rows.getLong(2),rows.getInt(3));}
        }
    }
    private static ApiException missing(){return new ApiException(404,"NOT_FOUND","Gift or video not found.");}
}
