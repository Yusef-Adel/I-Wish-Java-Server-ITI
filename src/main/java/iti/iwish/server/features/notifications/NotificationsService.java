package iti.iwish.server.features.notifications;

import iti.iwish.server.common.http.ApiException;
import java.sql.SQLException;
import java.util.List;

public class NotificationsService {
    private final NotificationsRepository repository;
    public NotificationsService() { this(new NotificationsRepository()); }
    public NotificationsService(NotificationsRepository repository) { this.repository=repository; }
    public record Page(List<Notification> items,String nextAfterId) {}
    public Page list(long user,long after,int limit) throws SQLException {
        var rows=repository.list(user,after,limit+1);
        boolean more=rows.size()>limit;
        var items=List.copyOf(rows.subList(0,Math.min(rows.size(),limit)));
        return new Page(items,more?items.getLast().id():null);
    }
    public void markRead(long user,long id) throws SQLException {
        if(!repository.markRead(user,id))throw new ApiException(404,"NOT_FOUND","Notification not found.");
    }
}
