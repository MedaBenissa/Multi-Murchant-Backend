package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Config.ErpNext.ErpNextIntegrationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.IDN;
import java.net.InetAddress;
import java.net.Inet4Address;
import java.net.Inet6Address;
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
                if (!isRoutablePublicAddress(address)) {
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

    /** Rejects all non-public, documentation and special-use address ranges. */
    private boolean isRoutablePublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            int third = Byte.toUnsignedInt(bytes[2]);
            if (first == 0 || first == 10 || first == 127 || first >= 224) return false;
            if (first == 100 && second >= 64 && second <= 127) return false; // Shared address space.
            if (first == 169 && second == 254) return false;
            if (first == 172 && second >= 16 && second <= 31) return false;
            if (first == 192 && (second == 0 || second == 168 || second == 88 && third == 99 || second == 0 && third == 2)) return false;
            if (first == 198 && (second == 18 || second == 19 || second == 51 && third == 100)) return false;
            return !(first == 203 && second == 0 && third == 113);
        }
        if (!(address instanceof Inet6Address)) return false;
        int first = Byte.toUnsignedInt(bytes[0]);
        int second = Byte.toUnsignedInt(bytes[1]);
        if ((first & 0xfe) == 0xfc || (first == 0xfe && (second & 0xc0) == 0x80)) return false; // ULA/link local.
        if (first == 0xff) return false;
        // IPv4-mapped IPv6 addresses must receive the IPv4 special-range checks too.
        boolean mapped = true;
        for (int index = 0; index < 10; index++) mapped &= bytes[index] == 0;
        if (mapped && bytes[10] == (byte) 0xff && bytes[11] == (byte) 0xff) {
            try {
                return isRoutablePublicAddress(InetAddress.getByAddress(new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]}));
            } catch (UnknownHostException ignored) {
                return false;
            }
        }
        // Unspecified/loopback and the documentation range 2001:db8::/32.
        boolean allZero = true;
        for (byte value : bytes) allZero &= value == 0;
        if (allZero || (first == 0x20 && second == 0x01 && bytes[2] == 0x0d && bytes[3] == (byte) 0xb8)) return false;
        boolean loopback = true;
        for (int index = 0; index < 15; index++) loopback &= bytes[index] == 0;
        return !(loopback && bytes[15] == 1);
    }

    private ErpNextIntegrationException invalidSite() {
        return new ErpNextIntegrationException(
                HttpStatus.BAD_REQUEST,
                "INVALID_ERPNEXT_SITE",
                "Enter a public HTTPS ERPNext site address without a path, query, or fragment"
        );
    }
}
