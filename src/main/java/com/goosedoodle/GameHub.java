package com.goosedoodle;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@Component
public class GameHub {
    static final String[] AVATARS = {
        "goose_02", "goose_03", "goose_05", "goose_06", "goose_07", "goose_08",
        "goose_09", "goose_10", "goose_11", "goose_12", "goose_15", "goose_16",
        "goose_18", "goose_20", "goose_22", "goose_23", "goose_24", "goose_25"
    };
    static final String[] COLORS = {
        "#f43f5e", "#f97316", "#eab308", "#22c55e", "#14b8a6",
        "#3b82f6", "#8b5cf6", "#ec4899", "#06b6d4", "#84cc16"
    };
    static final int MAX_PLAYERS = 10;
    static final int MAX_ROOMS = 300;
    static final int MIN_PLAYERS = 2;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public static final class Session {
        final GameView view;
        Room room;
        Room.Player player;

        Session(GameView view) {
            this.view = view;
        }
    }

    private record Outcome(Room room, Room.Player player, String error) {
        static Outcome error(String message) {
            return new Outcome(null, null, message);
        }
    }

    private final Map<String, Room> rooms = new LinkedHashMap<>();
    private final ScheduledThreadPoolExecutor loop;
    private final SecureRandom secureRandom = new SecureRandom();

    public GameHub() {
        loop = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "goosedoodle-loop");
            thread.setDaemon(true);
            return thread;
        });
        loop.setRemoveOnCancelPolicy(true);
    }

    Session newSession(GameView view) {
        return new Session(view);
    }

    void submit(Runnable task) {
        if (loop.isShutdown()) return;
        loop.execute(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                t.printStackTrace();
            }
        });
    }

    private void startTicker(Room room) {
        room.ticker = loop.scheduleAtFixedRate(() -> {
            try {
                room.tick();
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }, Room.TICK_MS, Room.TICK_MS, TimeUnit.MILLISECONDS);
    }

    static String cleanName(String value) {
        if (value == null) return "";
        String cleaned = value.replaceAll("[\\x00-\\x1f\\x7f]", "").replaceAll("\\s+", " ").strip();
        return cleaned.length() > 16 ? cleaned.substring(0, 16) : cleaned;
    }

    static String cleanAvatar(String value) {
        if (value != null) {
            for (String avatar : AVATARS) {
                if (avatar.equals(value)) return avatar;
            }
        }
        return AVATARS[0];
    }

    private String makeCode() {
        StringBuilder out = new StringBuilder(4);
        for (int i = 0; i < 4; i++) out.append(CODE_CHARS.charAt(secureRandom.nextInt(CODE_CHARS.length())));
        return out.toString();
    }

    void onMessage(Session session, String raw) {
        JsonNode msg = Json.parse(raw);
        if (msg == null || !msg.isObject()) return;
        String type = Json.str(msg, "t");

        if ("create".equals(type) || "join".equals(type) || "public".equals(type)) {
            if (session.room != null) return;
            Outcome result;
            if ("create".equals(type)) {
                result = createRoom(session.view, Json.str(msg, "name"), Json.str(msg, "avatar"), Json.bool(msg, "isPublic"));
            } else if ("public".equals(type)) {
                result = joinPublic(session.view, Json.str(msg, "name"), Json.str(msg, "avatar"));
            } else {
                result = joinRoom(session.view, Json.str(msg, "code"), Json.str(msg, "name"), Json.str(msg, "avatar"));
            }
            if (result.error != null) {
                sendError(session.view, result.error);
                return;
            }
            session.room = result.room;
            session.player = result.player;
            return;
        }

        Room room = session.room;
        Room.Player player = session.player;
        if (room == null || player == null) return;

        switch (type) {
            case "leave" -> handleClose(session);
            case "settings" -> room.updateSettings(player.id(), msg);
            case "start" -> room.startGame(player.id());
            case "pick" -> room.pickWord(player.id(), Json.str(msg, "word"));
            case "seg" -> room.seg(player.id(), msg);
            case "undo" -> room.undo(player.id(), Json.str(msg, "sid"));
            case "clear" -> room.clear(player.id());
            case "guess" -> room.guess(player.id(), Json.str(msg, "text"));
            case "again" -> room.playAgain(player.id());
            case "lobby" -> room.backToLobby(player.id());
            default -> {
            }
        }
    }

    private void sendError(GameView view, String message) {
        ObjectNode msg = Json.obj();
        msg.put("t", "error");
        msg.put("message", message);
        view.sendToClient(Json.stringify(msg));
    }

    private Outcome createRoom(GameView view, String rawName, String rawAvatar, boolean isPublic) {
        String name = cleanName(rawName);
        if (name.isEmpty()) return Outcome.error("Please enter a nickname first.");
        if (rooms.size() >= MAX_ROOMS) {
            return Outcome.error("The pond is full right now. Please try again in a minute.");
        }
        String code = makeCode();
        while (rooms.containsKey(code)) code = makeCode();
        Room room = new Room(code, isPublic);
        rooms.put(code, room);
        Room.Player player = room.addPlayer(view, name, cleanAvatar(rawAvatar));
        startTicker(room);
        return new Outcome(room, player, null);
    }

    private Outcome joinRoom(GameView view, String rawCode, String rawName, String rawAvatar) {
        String name = cleanName(rawName);
        if (name.isEmpty()) return Outcome.error("Please enter a nickname first.");
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase(Locale.ROOT);
        Room room = rooms.get(code);
        if (room == null) return Outcome.error("Room \"" + code + "\" was not found. Check the code and try again.");
        if (!Room.PHASE_LOBBY.equals(room.phase)) {
            return Outcome.error("That game is already in progress. Wait for it to finish or make a new room.");
        }
        if (room.playerCount() >= MAX_PLAYERS) return Outcome.error("That room is full.");
        Room.Player player = room.addPlayer(view, name, cleanAvatar(rawAvatar));
        return new Outcome(room, player, null);
    }

    private Outcome joinPublic(GameView view, String rawName, String rawAvatar) {
        String name = cleanName(rawName);
        if (name.isEmpty()) return Outcome.error("Please enter a nickname first.");
        Room target = null;
        for (Room room : rooms.values()) {
            if (!room.isPublic || !Room.PHASE_LOBBY.equals(room.phase) || room.playerCount() >= MAX_PLAYERS) continue;
            if (target == null || room.playerCount() > target.playerCount()) target = room;
        }
        if (target == null) return createRoom(view, name, rawAvatar, true);
        return joinRoom(view, target.code, name, rawAvatar);
    }

    void handleClose(Session session) {
        Room room = session.room;
        Room.Player player = session.player;
        if (room == null || player == null) return;
        session.room = null;
        session.player = null;
        room.removePlayer(player.id());
        if (room.playerCount() == 0) {
            room.destroy();
            rooms.remove(room.code);
        }
    }
}
