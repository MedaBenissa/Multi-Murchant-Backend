package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Config.ErpNext.ErpNextIntegrationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.IDN;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

@Component
public class ErpNextSiteValidator {
    private final ErpNextIntegrationProperties properties;

    public ErpNextSiteValidator(ErpNextIntegrationProperties properties) {
        this.properties = properties;
    }

    public URI normalizeAndValidate(String rawBaseUrl) {
        if (rawBaseUrl == null || rawBaseUrl.isBlank() || rawBaseUrl.length() > 2048) {
            throw invalidSite();
        }

        try {
            URI input = new URI(rawBaseUrl.trim());
            if (!"https".equalsIgnoreCase(input.getScheme())
                    || input.getHost() == null
                    || input.getUserInfo() != null
                    || input.getQuery() != null
                    || input.getFragment() != null
                    || (input.getPath() != null && !input.getPath().isBlank() && !"/".equals(input.getPath()))) {
                throw invalidSite();
            }

            String host = IDN.toASCII(input.getHost(), IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            int port = input.getPort();
            if (port == 0 || port > 65535) {
                throw invalidSite();
            }

            assertPublicAddresses(host);
            return new URI("https", null, host, port, null, null, null);
        } catch (URISyntaxException | IllegalArgumentException exception) {
            throw invalidSite();
        }
    }

    public void validateResolvedHost(URI baseUri) {
        assertPublicAddresses(baseUri.getHost());
    }

    private void assertPublicAddresses(String host) {
        if (properties.isAllowPrivateNetworks()) {
            return;
        }

        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) {
                throw invalidSite();
            }

            for (InetAddress address : addresses) {
                if (address.isAnyLocalAddress()
                        || address.isLoopbackAddress()
                        || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress()
                        || address.isMulticastAddress()) {
                    throw invalidSite();
                }
            }
        } catch (UnknownHostException exception) {
            throw new ErpNextIntegrationException(
                    HttpStatus.BAD_REQUEST,
                    "ERPNEXT_SITE_UNREACHABLE",
                    "The ERPNext site address could not be resolved"
            );
        }
    }

    private ErpNextIntegrationException invalidSite() {
        return new ErpNextIntegrationException(
                HttpStatus.BAD_REQUEST,
                "INVALID_ERPNEXT_SITE",
                "Enter a public HTTPS ERPNext site address without a path, query, or fragment"
        );
    }
}
