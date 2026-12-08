package iti.iwish.server.features.gifts;

import iti.iwish.server.common.auth.SessionService;
import iti.iwish.server.common.http.*;
import java.nio.file.Files;
import java.nio.file.LinkOption;

public class GiftsController {
    private final GiftsService service;
    public GiftsController(){this(new GiftsService());}
    public GiftsController(GiftsService service){this.service=service;}
    public void registerRoutes(Router router) {
        router.add("GET","/api/gifts/{id}",e->{
            long user=SessionService.requireUser(e);HttpRequests.noQuery(e);
            HttpResponses.send(e,200,service.find(user,Router.id(e,3)));
        }).add("PUT","/api/gifts/{id}/video",e->{
            long user=SessionService.requireUser(e);HttpRequests.noQuery(e);
            String type=e.getRequestHeaders().getFirst("Content-Type");
            if(type==null||!type.equalsIgnoreCase("video/mp4"))throw new ApiException(415,"UNSUPPORTED_MEDIA_TYPE","Upload raw video/mp4 bytes.");
            // Enforce the actual streaming limit in GiftsService. An early length-only rejection
            // leaves a large request unread and Java 21 can reset the connection before JSON arrives.
            HttpResponses.send(e,200,service.upload(user,Router.id(e,3),e.getRequestBody()));
        }).add("GET","/api/media/{id}",e->{
            long user=SessionService.requireUser(e);HttpRequests.noQuery(e);
            var media=service.authorizedMedia(user,Router.id(e,3));
            var path=service.mediaPath(media);
            try(var input=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS);e) {
                e.getResponseHeaders().set("Content-Type","video/mp4");
                e.getResponseHeaders().set("Content-Disposition","inline; filename=\"greeting.mp4\"");
                e.getResponseHeaders().set("Cache-Control","no-store");
                e.getResponseHeaders().set("X-Content-Type-Options","nosniff");
                e.sendResponseHeaders(200,media.byteSize());
                input.transferTo(e.getResponseBody());
            }
        });
    }
}
