package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.entity.Route;
import io.github.lowvisjacket.lateagain.data.entity.RouteShape;
import io.github.lowvisjacket.lateagain.data.repository.RouteRepository;
import io.github.lowvisjacket.lateagain.data.repository.RouteShapeRepository;
import org.springframework.stereotype.Service;

import java.lang.module.FindException;
import java.util.*;

@Service
public class RouteService {

    private final RouteRepository routeRepository;
    private final RouteShapeRepository routeShapeRepository;

    public RouteService(RouteRepository routeRepository, RouteShapeRepository routeShapeRepository) {
        this.routeRepository = routeRepository;
        this.routeShapeRepository = routeShapeRepository;
    }

    public Map<String, String> getRoutes() {
        HashMap<String, String> routeSet = new HashMap<>();
        List<Route> routes = routeRepository.getAllRoutes();
        routes.stream().map(route -> {
                    if (route.getId() != null && route.getRouteLabel() != null) {
                        routeSet.put("id", route.getId());
                        routeSet.put("label", route.getRouteLabel());
                    }
            return routeSet;
        });
        return routeSet;
    }

    public List<RouteShape> getRouteShapeById(String id) {
        List<RouteShape> routeShapes = routeShapeRepository.findByIdRouteId(id);
        if (routeShapes.isEmpty()) throw new FindException("No Shapes found with route_id: " + id);
        return routeShapes;
    }
}
