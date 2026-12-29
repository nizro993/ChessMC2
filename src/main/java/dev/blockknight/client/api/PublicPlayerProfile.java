package dev.blockknight.client.api;

public record PublicPlayerProfile(
        String username,
        String name,
        String title,
        String profileUrl,
        Integer bulletRating,
        Integer blitzRating,
        Integer rapidRating,
        long joinedEpochSeconds
) {}
