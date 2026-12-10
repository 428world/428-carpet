package smp.carpet428.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import smp.carpet428.network.GuideEditPayload;

final class GuideRequest {
    private GuideRequest() {}

    /** Envía una operación; si el texto es largo, antes manda el principio en trozos "append". */
    static void send(String op, String folder, String title, String value, String lang) {
        String f = folder == null ? "" : folder, t = title == null ? "" : title, v = value == null ? "" : value;
        int max = GuideEditPayload.MAX_VALUE;
        int start = 0;
        while (v.length() - start > max) {
            int end = start + max;
            if (Character.isHighSurrogate(v.charAt(end - 1))) end--;
            ClientPlayNetworking.send(new GuideEditPayload("append", "", "", v.substring(start, end), lang));
            start = end;
        }
        ClientPlayNetworking.send(new GuideEditPayload(op, f, t, v.substring(start), lang));
    }
}
