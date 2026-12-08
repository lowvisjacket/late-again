package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.endpoints.RouteDto;
import io.github.lowvisjacket.lateagain.data.endpoints.ShapeDto;
import io.github.lowvisjacket.lateagain.data.entity.RouteShape;
import io.github.lowvisjacket.lateagain.data.repository.RouteRepository;
import io.github.lowvisjacket.lateagain.data.repository.RouteShapeRepository;
import io.github.lowvisjacket.lateagain.data.repository.ShapePointRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;

@Service
public class RouteService {

    private final RouteRepository routeRepository;
    private final RouteShapeRepository routeShapeRepository;
    private final ShapePointRepository shapePointRepository;

    public RouteService(RouteRepository routeRepository,
                        RouteShapeRepository routeShapeRepository,
                        ShapePointRepository shapePointRepository) {
        this.routeRepository = routeRepository;
        this.routeShapeRepository = routeShapeRepository;
        this.shapePointRepository = shapePointRepository;
    }

    /** Every route of one agency as {id, label}, sorted by label. */
    public List<RouteDto> getRoutes(String feed) {
        return routeRepository.findByFeed(feed).stream()
                .map(RouteDto::from)
                .sorted(Comparator.comparing(RouteDto::label))
                .toList();
    }

    /** The drawable lines of a route: each of its shapes with its points in order. 404 if it has none. */
    public List<ShapeDto> getRouteShapes(String routeId) {
        List<RouteShape> links = routeShapeRepository.findByIdRouteId(routeId);
        if (links.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No shapes found for route_id: " + routeId);
        }
        return links.stream()
                .map(link -> new ShapeDto(
                        link.getId().getShapeId(),
                        link.getDirectionId(),
                        shapePointRepository.findByIdShapeIdOrderByIdSequenceAsc(link.getId().getShapeId()).stream()
                                .map(p -> new double[]{p.getLatitude(), p.getLongitude()})
                                .toList()))
                .toList();
    }
}
