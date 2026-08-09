package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses coordinates already embedded in a Google Maps URL. It deliberately
 * never follows short links: doing so would turn public checkout input into an
 * outbound network request and introduce an SSRF risk.
 */
public final class GoogleMapsLocationParser {
    private static final int MAX_LENGTH = 2048;
    private static final Pattern AT_COORDINATES = Pattern.compile(
            "@(-?\\d{1,2}(?:\\.\\d+)?),(-?\\d{1,3}(?:\\.\\d+)?)"
    );
    private static final Pattern QUERY_COORDINATES = Pattern.compile(
            "(?:^|[?&])(?:q|query|ll)=(-?\\d{1,2}(?:\\.\\d+)?),(-?\\d{1,3}(?:\\.\\d+)?)"
    );

    private GoogleMapsLocationParser() {
    }

    public static Location parse(String value) {
        if (value == null || value.isBlank()) {
            return new Location(null, null, null);
        }

        String url = value.trim();
        if (url.length() > MAX_LENGTH) {
            throw invalidLocation();
        }

        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException exception) {
            throw invalidLocation();
        }

        if (!"https".equalsIgnoreCase(uri.getScheme()) || !isGoogleMapsHost(uri.getHost())) {
            throw invalidLocation();
        }

        String decoded;
        try {
            decoded = URLDecoder.decode(url, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw invalidLocation();
        }
        Matcher matcher = AT_COORDINATES.matcher(decoded);
        boolean found = matcher.find();
        if (!found) {
            matcher = QUERY_COORDINATES.matcher(decoded);
            found = matcher.find();
        }
        if (!found) {
            return new Location(url, null, null);
        }

        try {
            BigDecimal latitude = new BigDecimal(matcher.group(1));
            BigDecimal longitude = new BigDecimal(matcher.group(2));
            if (latitude.compareTo(BigDecimal.valueOf(-90)) < 0 || latitude.compareTo(BigDecimal.valueOf(90)) > 0
                    || longitude.compareTo(BigDecimal.valueOf(-180)) < 0 || longitude.compareTo(BigDecimal.valueOf(180)) > 0) {
                throw invalidLocation();
            }
            return new Location(url, latitude, longitude);
        } catch (NumberFormatException exception) {
            throw invalidLocation();
        }
    }

    private static boolean isGoogleMapsHost(String host) {
        if (host == null) {
            return false;
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        return normalized.equals("google.com")
                || normalized.endsWith(".google.com")
                || normalized.equals("maps.app.goo.gl")
                || normalized.equals("goo.gl");
    }

    private static DarbAssabilIntegrationException invalidLocation() {
        return new DarbAssabilIntegrationException(
                HttpStatus.BAD_REQUEST,
                "INVALID_GOOGLE_MAPS_LOCATION",
                "Provide a valid HTTPS Google Maps location link"
        );
    }

    public record Location(String url, BigDecimal latitude, BigDecimal longitude) {
    }
}
