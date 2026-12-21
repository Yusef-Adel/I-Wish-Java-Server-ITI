package iti.iwish.server.features.notifications;

import com.sun.net.httpserver.HttpExchange;
import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class NotificationsController {
    private final NotificationsService service;
    public NotificationsController(){this(new NotificationsService());}
    public NotificationsController(NotificationsService service){this.service=service;}
    public void registerRoutes(Router router) {
        router.add("GET","/api/notifications",e->{
            long user=SessionService.requireUser(e);
            var query=query(e);
            HttpResponses.send(e,200,service.list(user,number(query,"afterId",0,Long.MAX_VALUE),
                    (int)number(query,"limit",50,100)));
        }).add("PUT","/api/notifications/{id}/read",e->{
            long user=SessionService.requireUser(e);
            HttpRequests.noQuery(e);
            if(!HttpRequests.jsonObject(e).isEmpty())throw new ApiException(400,"VALIDATION_ERROR","This request takes an empty JSON object.");
            service.markRead(user,Router.id(e,3));
            HttpResponses.send(e,204,null);
        });
    }
    private static Map<String,String> query(HttpExchange e) {
        Map<String,String> result=new HashMap<>();
        String raw=e.getRequestURI().getRawQuery();
        if(raw==null)return result;
        try {
            for(String pair:raw.split("&",-1)) {
                String[] pieces=pair.split("=",-1);
                if(pieces.length!=2)throw invalid("Invalid query parameters.");
                String key=URLDecoder.decode(pieces[0],StandardCharsets.UTF_8);
                String value=URLDecoder.decode(pieces[1],StandardCharsets.UTF_8);
                if(!key.equals("afterId")&&!key.equals("limit")||result.putIfAbsent(key,value)!=null)
                    throw invalid("Unknown or duplicate query parameter.");
            }
            return result;
        }catch(IllegalArgumentException error){throw invalid("Invalid query parameters.");}
    }
    private static long number(Map<String,String> query,String key,long fallback,long max) {
        if(!query.containsKey(key))return fallback;
        try {
            String value=query.get(key);
            if(!value.matches("[1-9][0-9]{0,18}"))throw new NumberFormatException();
            long number=Long.parseLong(value);
            if(number>max)throw new NumberFormatException();
            return number;
        }catch(NumberFormatException error){throw invalid("Invalid "+key+".");}
    }
    private static ApiException invalid(String text){return new ApiException(400,"INVALID_QUERY",text);}
}
