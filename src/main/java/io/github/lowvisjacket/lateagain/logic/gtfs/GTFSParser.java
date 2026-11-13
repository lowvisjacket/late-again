package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

@Service
public class GTFSParser {

    public void parse(InputStream inputStream) throws IOException {
       FeedMessage message = FeedMessage.parseFrom(inputStream);

       for (FeedEntity entity: message.getEntityList()) {
           if (entity.hasTripUpdate()); //...
           if (entity.hasAlert());
           if (entity.hasVehicle());
       }
    }
}
