package io.github.lowvisjacket.lateagain.data.endpoints;

import java.util.List;

/** One drawable line of a route. {@code points} are [latitude, longitude] pairs in drawing order. */
public record ShapeDto(String shapeId, Integer directionId, List<double[]> points) {}
