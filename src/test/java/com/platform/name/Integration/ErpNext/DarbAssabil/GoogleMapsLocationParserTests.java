package com.platform.name.Integration.ErpNext.DarbAssabil;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GoogleMapsLocationParserTests {

    @Test
    void parsesCoordinatesEmbeddedInGoogleMapsUrl() {
        GoogleMapsLocationParser.Location location = GoogleMapsLocationParser.parse(
                "https://www.google.com/maps/@32.8872,13.1913,16z"
        );

        assertEquals(new BigDecimal("32.8872"), location.latitude());
        assertEquals(new BigDecimal("13.1913"), location.longitude());
    }

    @Test
    void retainsGoogleShortLinkWithoutResolvingIt() {
        GoogleMapsLocationParser.Location location = GoogleMapsLocationParser.parse(
                "https://maps.app.goo.gl/example"
        );

        assertNull(location.latitude());
        assertNull(location.longitude());
    }

    @Test
    void rejectsUntrustedOrNonHttpsUrls() {
        assertThrows(
                DarbAssabilIntegrationException.class,
                () -> GoogleMapsLocationParser.parse("https://example.com/?q=32.8,13.1")
        );
        assertThrows(
                DarbAssabilIntegrationException.class,
                () -> GoogleMapsLocationParser.parse("http://google.com/maps?q=32.8,13.1")
        );
    }
}
