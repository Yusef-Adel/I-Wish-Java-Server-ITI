package iti.iwish.server.features.notifications;

import iti.iwish.server.common.database.Database;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class NotificationsRepository {
    public List<Notification> list(long user, long after, int limit) throws SQLException {
        try (var db = Database.openConnection(); var q = db.prepareStatement("""
                SELECT n.id,n.kind,n.completion_id,g.wish_item_id,n.created_at,n.read_at
                FROM notifications n JOIN gift_completions g ON g.id=n.completion_id
                WHERE n.recipient_id=? AND n.id>? ORDER BY n.id LIMIT ?
                """)) {
            q.setLong(1,user); q.setLong(2,after); q.setInt(3,limit);
            try (var rows=q.executeQuery()) {
                List<Notification> items=new ArrayList<>();
                while(rows.next()) {
                    var read=rows.getTimestamp("read_at");
                    items.add(new Notification(rows.getString("id"),rows.getString("kind"),
                            rows.getString("completion_id"),rows.getString("wish_item_id"),
                            rows.getTimestamp("created_at").toInstant().toString(),
                            read==null?null:read.toInstant().toString()));
                }
                return items;
            }
        }
    }

    public boolean markRead(long user,long id) throws SQLException {
        try(var db=Database.openConnection();var q=db.prepareStatement(
                "UPDATE notifications SET read_at=COALESCE(read_at,CURRENT_TIMESTAMP(6)) WHERE id=? AND recipient_id=?")) {
            q.setLong(1,id);q.setLong(2,user);
            if(q.executeUpdate()>0)return true;
            try(var exists=db.prepareStatement("SELECT id FROM notifications WHERE id=? AND recipient_id=?")) {
                exists.setLong(1,id);exists.setLong(2,user);
                try(var rows=exists.executeQuery()){return rows.next();}
            }
        }
    }
}
