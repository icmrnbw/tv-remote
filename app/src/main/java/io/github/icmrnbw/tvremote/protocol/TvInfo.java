package io.github.icmrnbw.tvremote.protocol;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything a TV says about itself over Wi‑Fi: its SSDP announcement (the "Server" line
 * usually names the OS) and its UPnP / DLNA / DIAL descriptions (maker, model, version).
 * None of these standards has a field for Bluetooth, so that is only reported if the TV
 * happens to mention it somewhere. Takes a few seconds; call it off the UI thread.
 */
public final class TvInfo {
    private TvInfo() {}

    /** Ports and paths where TVs like this one keep their device descriptions. */
    private static final String[] DESCRIPTION_PATHS = {
            ":2870/dmr.xml", ":2870/description.xml", ":2875/dmr.xml", ":2875/description.xml",
            ":49152/description.xml", ":1400/xml/device_description.xml",
            ":56790/dd.xml", ":56789/dd.xml", ":8008/ssdp/device-desc.xml",
    };

    private static final String[] FIELDS = {
            "friendlyName", "manufacturer", "manufacturerURL", "modelName", "modelNumber",
            "modelDescription", "modelURL", "serialNumber", "UDN", "deviceType",
    };

    // Vendor fields that often carry the firmware version.
    private static final Pattern VERSION_TAG = Pattern.compile(
            "<((?:\\w+:)?\\w*(?:[Vv]ersion|[Ff]irmware|[Ss]oftware)\\w*)>([^<]{1,80})</");
    private static final Pattern BLUETOOTH = Pattern.compile("(?i)bluetooth|\\bBLE\\b|\\bHID\\b|\\bA2DP\\b");

    public static String read(String host) {
        Map<String, Set<String>> facts = new LinkedHashMap<>();
        Set<String> urls = new LinkedHashSet<>();
        Set<String> servers = new LinkedHashSet<>();
        Set<String> types = new LinkedHashSet<>();
        Set<String> bluetooth = new LinkedHashSet<>();

        for (String reply : ssdp(host)) {
            String server = header(reply, "server");
            if (server != null) servers.add(server);
            String type = header(reply, "st");
            if (type != null) types.add(type);
            String location = header(reply, "location");
            if (location != null) urls.add(location);
            if (BLUETOOTH.matcher(reply).find()) bluetooth.add("SSDP: " + firstMatchLine(reply));
        }
        for (String path : DESCRIPTION_PATHS) urls.add("http://" + host + path);

        List<String> loaded = new ArrayList<>();
        for (String url : urls) {
            String[] got = fetch(url);
            if (got == null) continue;
            String xml = got[1];
            if (!xml.contains("<device")) continue;
            loaded.add(url);
            if (got[0] != null) servers.add(got[0]);
            for (String field : FIELDS) {
                Matcher m = Pattern.compile("<(?:\\w+:)?" + field + ">\\s*([^<]*?)\\s*</").matcher(xml);
                while (m.find()) if (!m.group(1).isEmpty()) add(facts, field, m.group(1));
            }
            Matcher v = VERSION_TAG.matcher(xml);
            while (v.find()) add(facts, v.group(1), v.group(2).trim());
            Matcher s = Pattern.compile("<serviceType>\\s*([^<]+?)\\s*</").matcher(xml);
            while (s.find()) add(facts, "service", s.group(1));
            if (BLUETOOTH.matcher(xml).find()) bluetooth.add(url + ": " + firstMatchLine(xml));
        }

        StringBuilder out = new StringBuilder();
        out.append("TV address: ").append(host).append('\n');
        line(out, "Name", facts.get("friendlyName"));
        line(out, "Maker", facts.get("manufacturer"));
        line(out, "Model", facts.get("modelName"));
        line(out, "Model number", facts.get("modelNumber"));
        line(out, "Description", facts.get("modelDescription"));
        line(out, "Serial", facts.get("serialNumber"));
        for (Map.Entry<String, Set<String>> e : facts.entrySet()) {
            String k = e.getKey();
            if (k.matches("(?i).*(version|firmware|software).*")) line(out, k, e.getValue());
        }
        line(out, "System (Server line)", servers);
        out.append('\n');
        out.append("Bluetooth: ");
        if (bluetooth.isEmpty()) {
            out.append("not reported. Over Wi‑Fi the TV describes itself only through media standards "
                    + "(DLNA, DIAL), and those have no Bluetooth field, so this doesn't mean it has none.\n");
        } else {
            out.append("mentioned by the TV:\n");
            for (String b : bluetooth) out.append("  ").append(b).append('\n');
        }
        out.append('\n');
        line(out, "Web pages", facts.get("manufacturerURL"));
        line(out, "", facts.get("modelURL"));
        line(out, "Services", facts.get("service"));
        line(out, "Announces", types);
        line(out, "Device type", facts.get("deviceType"));
        line(out, "ID", facts.get("UDN"));
        out.append("Read from: ").append(loaded.isEmpty() ? "nothing answered" : String.join(", ", loaded)).append('\n');
        return out.toString();
    }

    private static void add(Map<String, Set<String>> facts, String key, String value) {
        Set<String> s = facts.get(key);
        if (s == null) {
            s = new LinkedHashSet<>();
            facts.put(key, s);
        }
        s.add(value);
    }

    private static void line(StringBuilder out, String label, Set<String> values) {
        if (values == null || values.isEmpty()) return;
        if (!label.isEmpty()) out.append(label).append(": ");
        out.append(String.join(" · ", values)).append('\n');
    }

    private static String firstMatchLine(String text) {
        Matcher m = BLUETOOTH.matcher(text);
        if (!m.find()) return "";
        int start = Math.max(0, m.start() - 60);
        int end = Math.min(text.length(), m.end() + 60);
        return text.substring(start, end).replaceAll("\\s+", " ").trim();
    }

    /** SSDP replies from {@code host}: a search sent straight to it and to the multicast group. */
    static List<String> ssdp(String host) {
        List<String> replies = new ArrayList<>();
        String search = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n"
                + "MX: 2\r\nST: ssdp:all\r\n\r\n";
        byte[] request = search.getBytes(StandardCharsets.US_ASCII);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(400);
            InetAddress tv = InetAddress.getByName(host);
            InetAddress group = InetAddress.getByName("239.255.255.250");
            socket.send(new DatagramPacket(request, request.length, tv, 1900));
            socket.send(new DatagramPacket(request, request.length, group, 1900));
            long end = System.currentTimeMillis() + 3000;
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < end) {
                DatagramPacket reply = new DatagramPacket(buf, buf.length);
                try {
                    socket.receive(reply);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                if (!reply.getAddress().equals(tv)) continue;
                replies.add(new String(reply.getData(), 0, reply.getLength(), StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {
            // No multicast on this network; the descriptions below may still answer.
        }
        return replies;
    }

    /** {Server header, body} or null. */
    private static String[] fetch(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(1500);
            c.setReadTimeout(2500);
            try {
                if (c.getResponseCode() != 200) return null;
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0 && out.size() < 256 * 1024) out.write(buf, 0, n);
                    return new String[] {c.getHeaderField("Server"), new String(out.toByteArray(), StandardCharsets.UTF_8)};
                }
            } finally {
                c.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String header(String response, String name) {
        for (String l : response.split("\r?\n")) {
            int colon = l.indexOf(':');
            if (colon > 0 && l.substring(0, colon).trim().toLowerCase(Locale.US).equals(name)) {
                return l.substring(colon + 1).trim();
            }
        }
        return null;
    }
}
