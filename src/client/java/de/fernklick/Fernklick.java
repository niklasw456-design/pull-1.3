package de.fernklick;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.net.*;
import java.util.concurrent.atomic.AtomicInteger;

public class Fernklick implements ClientModInitializer {
    private static final int PORT = 25599;
    private static final String SIGNAL = "fernklick";
    private static final String[] NAMEN = {"Rechtsklick", "Linksklick", "Springen"};

    private final AtomicInteger offen = new AtomicInteger();
    private DatagramSocket socket;
    private KeyMapping gedrueckt;
    private int aktion = 0;
    private int haltenTicks = 0;

    @Override
    public void onInitializeClient() {
        KeyMapping senden = taste("senden", InputConstants.KEY_G);
        KeyMapping empfang = taste("empfang", InputConstants.KEY_H);
        KeyMapping wechseln = taste("aktion", InputConstants.KEY_J);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (empfang.consumeClick()) umschalten(mc);
            while (wechseln.consumeClick()) {
                aktion = (aktion + 1) % NAMEN.length;
                melden(mc, "Aktion: " + NAMEN[aktion]);
            }
            while (senden.consumeClick()) {
                if (socket == null) signalSenden();
            }

            if (haltenTicks > 0 && --haltenTicks == 0) {
                gedrueckt.setDown(false);
            } else if (haltenTicks == 0 && offen.get() > 0 && mc.player != null) {
                offen.decrementAndGet();
                ausfuehren(mc);
            }
        });
    }

    private static KeyMapping taste(String name, int code) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.fernklick." + name, code, KeyMapping.Category.MISC));
    }

    private void ausfuehren(Minecraft mc) {
        gedrueckt = switch (aktion) {
            case 1 -> mc.options.keyAttack;
            case 2 -> mc.options.keyJump;
            default -> mc.options.keyUse;
        };
        KeyMapping.click(KeyMappingHelper.getBoundKeyOf(gedrueckt));
        gedrueckt.setDown(true);
        haltenTicks = 2;
    }

    private void umschalten(Minecraft mc) {
        if (socket != null) {
            socket.close();
            socket = null;
            offen.set(0);
            melden(mc, "Empfang AUS");
            return;
        }
        try {
            DatagramSocket s = new DatagramSocket(PORT, InetAddress.getLoopbackAddress());
            socket = s;
            Thread t = new Thread(() -> {
                byte[] puffer = new byte[32];
                while (!s.isClosed()) {
                    try {
                        DatagramPacket p = new DatagramPacket(puffer, puffer.length);
                        s.receive(p);
                        if (SIGNAL.equals(new String(p.getData(), 0, p.getLength()))) offen.set(1);
                    } catch (Exception ignoriert) {
                        // Socket wurde geschlossen
                    }
                }
            }, "fernklick-empfang");
            t.setDaemon(true);
            t.start();
            melden(mc, "Empfang AN, Aktion: " + NAMEN[aktion]);
        } catch (SocketException e) {
            melden(mc, "Port belegt: Empfang läuft schon im anderen Fenster?");
        }
    }

    private static void signalSenden() {
        try (DatagramSocket s = new DatagramSocket()) {
            byte[] daten = SIGNAL.getBytes();
            s.send(new DatagramPacket(daten, daten.length, InetAddress.getLoopbackAddress(), PORT));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void melden(Minecraft mc, String text) {
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal(text));
    }
}
