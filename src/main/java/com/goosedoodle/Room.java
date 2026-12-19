package com.goosedoodle;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

final class Room {
    static final String PHASE_LOBBY = "lobby";
    static final String PHASE_CHOOSING = "choosing";
    static final String PHASE_DRAWING = "drawing";
    static final String PHASE_TURN_END = "turnEnd";
    static final String PHASE_GAME_END = "gameEnd";

    static final int CHOOSE_SECONDS = 15;
    static final long TURN_END_MS = readTurnEndMs();
    static final long TICK_MS = 250;
    static final int[] ROUND_OPTIONS = {2, 3, 4, 5};
    static final int[] TIME_OPTIONS = {60, 80, 100, 120};
    static final int[] DIFF_POINTS = {0, 100, 150, 200};
    static final double[] HINT_FRACTIONS = {0.4, 0.65, 0.85};

    static final class Player {
        final String id;
        final String name;
        final String avatar;
        final String color;
        int score;
        boolean guessed;
        final GameView view;

        Player(String id, String name, String avatar, String color, GameView view) {
            this.id = id;
            this.name = name;
            this.avatar = avatar;
            this.color = color;
            this.view = view;
        }

        String id() {
            return id;
        }
    }

    final String code;
    final boolean isPublic;
    final LinkedHashMap<String, Player> players = new LinkedHashMap<>();

    String hostId;
    int rounds = 3;
    int drawTime = 80;
    String phase = PHASE_LOBBY;
    int gameId = 0;
    int round = 1;
    int turnIndex = 0;
    List<String> turnOrder = new ArrayList<>();
    int totalTurns = 0;
    String drawerId;
    Words.Word word;
    List<Words.Word> wordChoices = new ArrayList<>();
    Set<Integer> revealed = new HashSet<>();
    Set<String> usedWords = new HashSet<>();
    int guessedCount = 0;
    String turnEndReason;
    ArrayNode results;
    Long deadline;
    Integer lastLeft;
    int hintCount = 0;
    ScheduledFuture<?> ticker;

    Room(String code, boolean isPublic) {
        this.code = code;
        this.isPublic = isPublic;
    }

    private static long readTurnEndMs() {
        String raw = System.getenv("GD_TURN_END_MS");
        if (raw != null) {
            try {
                long value = Long.parseLong(raw.trim());
                if (value > 0) return value;
            } catch (NumberFormatException ignored) {
            }
        }
        return 4000;
    }

    void destroy() {
        if (ticker != null) ticker.cancel(false);
    }

    int playerCount() {
        return players.size();
    }

    private void send(Player player, ObjectNode message) {
        player.view.sendToClient(Json.stringify(message));
    }

    private void broadcastState() {
        for (Player player : players.values()) {
            ObjectNode msg = Json.obj();
            msg.put("t", "state");
            msg.set("state", getStateFor(player));
            send(player, msg);
        }
    }

    private void broadcastChat(ObjectNode entry) {
        for (Player player : players.values()) {
            ObjectNode msg = Json.obj();
            msg.put("t", "chat");
            msg.set("entry", entry);
            send(player, msg);
        }
    }

    private void sendError(Player player, String message) {
        ObjectNode msg = Json.obj();
        msg.put("t", "error");
        msg.put("message", message);
        send(player, msg);
    }

    private String pickColor() {
        Set<String> taken = new HashSet<>();
        for (Player player : players.values()) taken.add(player.color);
        for (String color : GameHub.COLORS) {
            if (!taken.contains(color)) return color;
        }
        return GameHub.COLORS[players.size() % GameHub.COLORS.length];
    }

    Player addPlayer(GameView view, String name, String avatar) {
        String id = UUID.randomUUID().toString();
        Player player = new Player(id, name, avatar, pickColor(), view);
        players.put(id, player);
        if (hostId == null) hostId = id;
        broadcastState();
        return player;
    }

    void removePlayer(String id) {
        Player player = players.get(id);
        if (player == null) return;
        boolean wasDrawer = id.equals(drawerId);
        String name = player.name;
        players.remove(id);
        if (players.isEmpty()) return;
        if (id.equals(hostId)) {
            hostId = players.keySet().iterator().next();
        }
        boolean active = PHASE_CHOOSING.equals(phase) || PHASE_DRAWING.equals(phase) || PHASE_TURN_END.equals(phase);
        if (!active) {
            broadcastState();
            return;
        }
        if (players.size() < GameHub.MIN_PLAYERS) {
            abortToLobby();
            return;
        }
        if (PHASE_CHOOSING.equals(phase) || PHASE_DRAWING.equals(phase)) {
            if (wasDrawer) {
                endTurn("drawerLeft", name + " left the game.");
                return;
            }
            if (PHASE_DRAWING.equals(phase) && allGuessersGuessed()) {
                endTurn("allGuessed", null);
                return;
            }
        }
        broadcastState();
    }

    private void abortToLobby() {
        phase = PHASE_LOBBY;
        deadline = null;
        drawerId = null;
        word = null;
        wordChoices = new ArrayList<>();
        revealed = new HashSet<>();
        results = null;
        turnIndex = 0;
        turnOrder = new ArrayList<>();
        totalTurns = 0;
        round = 1;
        turnEndReason = null;
        for (Player player : players.values()) {
            player.score = 0;
            player.guessed = false;
        }
        broadcastState();
    }

    void updateSettings(String playerId, JsonNode data) {
        if (!PHASE_LOBBY.equals(phase) || hostId == null || !hostId.equals(playerId)) return;
        double rawRounds = Json.num(data, "rounds");
        double rawTime = Json.num(data, "drawTime");
        if (contains(ROUND_OPTIONS, rawRounds)) rounds = (int) rawRounds;
        if (contains(TIME_OPTIONS, rawTime)) drawTime = (int) rawTime;
        broadcastState();
    }

    private static boolean contains(int[] options, double value) {
        if (Double.isNaN(value)) return false;
        for (int option : options) {
            if (option == value) return true;
        }
        return false;
    }

    void startGame(String playerId) {
        if (!PHASE_LOBBY.equals(phase) || hostId == null || !hostId.equals(playerId)) return;
        if (players.size() < GameHub.MIN_PLAYERS) {
            Player player = players.get(playerId);
            if (player != null) sendError(player, "You need at least 2 players to start.");
            return;
        }
        beginGame();
    }

    void playAgain(String playerId) {
        if (!PHASE_GAME_END.equals(phase) || hostId == null || !hostId.equals(playerId)) return;
        if (players.size() < GameHub.MIN_PLAYERS) return;
        beginGame();
    }

    void backToLobby(String playerId) {
        if (!PHASE_GAME_END.equals(phase) || hostId == null || !hostId.equals(playerId)) return;
        abortToLobby();
    }

    private void beginGame() {
        gameId++;
        results = null;
        usedWords = new HashSet<>();
        for (Player player : players.values()) {
            player.score = 0;
            player.guessed = false;
        }
        turnOrder = shuffle(new ArrayList<>(players.keySet()));
        totalTurns = rounds * turnOrder.size();
        turnIndex = 0;
        round = 1;
        drawerId = null;
        word = null;
        turnEndReason = null;
        for (Player player : players.values()) {
            ObjectNode msg = Json.obj();
            msg.put("t", "chatReset");
            send(player, msg);
        }
        beginTurn();
    }

    private static <T> List<T> shuffle(List<T> list) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = list.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            T tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
        return list;
    }

    private void beginTurn() {
        if (players.size() < GameHub.MIN_PLAYERS) {
            abortToLobby();
            return;
        }
        int idx = turnIndex;
        while (idx < totalTurns && !players.containsKey(turnOrder.get(idx % turnOrder.size()))) {
            idx++;
        }
        if (idx >= totalTurns) {
            endGame();
            return;
        }
        turnIndex = idx;
        round = idx / turnOrder.size() + 1;
        drawerId = turnOrder.get(idx % turnOrder.size());
        for (Player player : players.values()) player.guessed = false;
        word = null;
        revealed = new HashSet<>();
        wordChoices = pickChoices();
        guessedCount = 0;
        turnEndReason = null;
        hintCount = 0;
        phase = PHASE_CHOOSING;
        deadline = System.currentTimeMillis() + CHOOSE_SECONDS * 1000L;
        lastLeft = null;
        broadcastState();
    }

    private List<Words.Word> pickChoices() {
        List<Words.Word> picks = new ArrayList<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int diff = 1; diff <= 3; diff++) {
            List<Words.Word> pool = new ArrayList<>();
            for (Words.Word w : Words.byDiff(diff)) {
                if (!usedWords.contains(Words.normalize(w.word()))) pool.add(w);
            }
            if (pool.isEmpty()) {
                for (Words.Word w : Words.byDiff(diff)) usedWords.remove(Words.normalize(w.word()));
                pool = new ArrayList<>(Words.byDiff(diff));
            }
            Words.Word choice = pool.get(random.nextInt(pool.size()));
            usedWords.add(Words.normalize(choice.word()));
            picks.add(choice);
        }
        return picks;
    }

    void pickWord(String playerId, String rawWord) {
        if (!PHASE_CHOOSING.equals(phase) || drawerId == null || !drawerId.equals(playerId)) return;
        String wanted = rawWord == null ? "" : rawWord.toLowerCase(Locale.ROOT);
        Words.Word choice = null;
        for (Words.Word candidate : wordChoices) {
            if (candidate.word().toLowerCase(Locale.ROOT).equals(wanted)) {
                choice = candidate;
                break;
            }
        }
        if (choice == null) return;
        word = choice;
        revealed = new HashSet<>();
        guessedCount = 0;
        hintCount = 0;
        phase = PHASE_DRAWING;
        deadline = System.currentTimeMillis() + drawTime * 1000L;
        lastLeft = null;
        broadcastState();
    }

    void seg(String playerId, JsonNode data) {
        if (!PHASE_DRAWING.equals(phase) || drawerId == null || !drawerId.equals(playerId)) return;
        double x1 = Json.num(data, "x1");
        double y1 = Json.num(data, "y1");
        double x2 = Json.num(data, "x2");
        double y2 = Json.num(data, "y2");
        double size = Json.num(data, "size");
        String color = Json.str(data, "color");
        String rawSid = Json.str(data, "sid");
        String sid = rawSid.length() > 40 ? rawSid.substring(0, 40) : rawSid;
        if (!okNum(x1, 900) || !okNum(y1, 600) || !okNum(x2, 900) || !okNum(y2, 600)) return;
        if (Double.isNaN(size) || size < 1 || size > 64) return;
        if (!"erase".equals(color) && !color.matches("^#[0-9a-fA-F]{6}$")) return;
        if (sid.isEmpty()) return;
        for (Player player : players.values()) {
            if (player.id.equals(playerId)) continue;
            ObjectNode msg = Json.obj();
            msg.put("t", "seg");
            msg.put("sid", sid);
            msg.put("x1", x1);
            msg.put("y1", y1);
            msg.put("x2", x2);
            msg.put("y2", y2);
            msg.put("color", color);
            msg.put("size", size);
            send(player, msg);
        }
    }

    private static boolean okNum(double value, double max) {
        return !Double.isNaN(value) && !Double.isInfinite(value) && value >= 0 && value <= max;
    }

    void undo(String playerId, String rawSid) {
        if (!PHASE_DRAWING.equals(phase) || drawerId == null || !drawerId.equals(playerId)) return;
        String clean = rawSid == null ? "" : rawSid;
        if (clean.length() > 40) clean = clean.substring(0, 40);
        if (clean.isEmpty()) return;
        for (Player player : players.values()) {
            if (player.id.equals(playerId)) continue;
            ObjectNode msg = Json.obj();
            msg.put("t", "undo");
            msg.put("sid", clean);
            send(player, msg);
        }
    }

    void clear(String playerId) {
        if (!PHASE_DRAWING.equals(phase) || drawerId == null || !drawerId.equals(playerId)) return;
        for (Player player : players.values()) {
            if (player.id.equals(playerId)) continue;
            ObjectNode msg = Json.obj();
            msg.put("t", "clear");
            send(player, msg);
        }
    }

    private boolean allGuessersGuessed() {
        for (Player player : players.values()) {
            if (player.id.equals(drawerId)) continue;
            if (!player.guessed) return false;
        }
        return true;
    }

    void guess(String playerId, String rawText) {
        if (!PHASE_DRAWING.equals(phase)) return;
        Player player = players.get(playerId);
        if (player == null || playerId.equals(drawerId) || player.guessed) return;
        String text = rawText == null ? "" : rawText.replaceAll("[\\x00-\\x1f\\x7f]", "").trim();
        if (text.length() > 80) text = text.substring(0, 80);
        String norm = Words.normalize(text);
        if (norm.isEmpty()) return;
        if (norm.equals(Words.normalize(word.word()))) {
            player.guessed = true;
            long totalMs = drawTime * 1000L;
            long leftMs = Math.max(0, deadline - System.currentTimeMillis());
            double ratio = Math.min(1, Math.max(0, (double) leftMs / totalMs));
            int order = guessedCount;
            int base = word.diff() >= 1 && word.diff() <= 3 ? DIFF_POINTS[word.diff()] : 100;
            long points = Math.round((base + 100) * (0.4 + 0.6 * ratio) * Math.max(0.5, 1 - 0.12 * order));
            long drawerPoints = Math.round(points * 0.3);
            player.score += (int) points;
            Player drawer = players.get(drawerId);
            if (drawer != null) drawer.score += (int) drawerPoints;
            guessedCount++;
            ObjectNode entry = Json.obj();
            entry.put("type", "correct");
            entry.put("playerId", player.id);
            entry.put("name", player.name);
            entry.put("avatar", player.avatar);
            entry.put("color", player.color);
            entry.put("points", points);
            entry.put("drawerPoints", drawerPoints);
            broadcastChat(entry);
            if (allGuessersGuessed()) {
                endTurn("allGuessed", null);
            } else {
                broadcastState();
            }
        } else {
            ObjectNode entry = Json.obj();
            entry.put("type", "guess");
            entry.put("playerId", player.id);
            entry.put("name", player.name);
            entry.put("color", player.color);
            entry.put("text", text);
            broadcastChat(entry);
        }
    }

    private void endTurn(String reason, String customText) {
        if (!PHASE_CHOOSING.equals(phase) && !PHASE_DRAWING.equals(phase)) return;
        phase = PHASE_TURN_END;
        turnEndReason = reason;
        deadline = System.currentTimeMillis() + TURN_END_MS;
        lastLeft = null;
        String text = null;
        if ("timeUp".equals(reason)) text = "Time's up!";
        else if ("allGuessed".equals(reason)) text = "Everyone guessed it!";
        else if ("drawerLeft".equals(reason)) text = customText != null ? customText : "The drawer left the game.";
        if (text != null) {
            ObjectNode entry = Json.obj();
            entry.put("type", "system");
            entry.put("text", text);
            broadcastChat(entry);
        }
        broadcastState();
    }

    private void endGame() {
        phase = PHASE_GAME_END;
        deadline = null;
        drawerId = null;
        List<Player> sorted = new ArrayList<>(players.values());
        Collator collator = Collator.getInstance(Locale.US);
        sorted.sort(Comparator.<Player>comparingInt((p) -> -p.score).thenComparing((a, b) -> collator.compare(a.name, b.name)));
        ArrayNode arr = Json.arr();
        for (int i = 0; i < sorted.size(); i++) {
            Player player = sorted.get(i);
            ObjectNode row = arr.addObject();
            row.put("rank", i + 1);
            row.put("id", player.id);
            row.put("name", player.name);
            row.put("avatar", player.avatar);
            row.put("color", player.color);
            row.put("score", player.score);
        }
        results = arr;
        broadcastState();
    }

    private String buildMask() {
        if (word == null) return "";
        String w = word.word();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < w.length(); i++) {
            char ch = w.charAt(i);
            String piece;
            if (ch == ' ') piece = " ";
            else if (isAlphaNum(ch)) piece = revealed.contains(i) ? String.valueOf(Character.toUpperCase(ch)) : "_";
            else piece = String.valueOf(ch);
            out.append(piece);
            if (i < w.length() - 1) out.append(' ');
        }
        return out.toString();
    }

    private static boolean isAlphaNum(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9');
    }

    private int phaseTotalTime() {
        if (PHASE_CHOOSING.equals(phase)) return CHOOSE_SECONDS;
        if (PHASE_DRAWING.equals(phase)) return drawTime;
        if (PHASE_TURN_END.equals(phase)) return (int) Math.ceil(TURN_END_MS / 1000.0);
        return 0;
    }

    private int currentTimeLeft() {
        if (deadline == null) return 0;
        return (int) Math.max(0, Math.ceil((deadline - System.currentTimeMillis()) / 1000.0));
    }

    private ObjectNode getStateFor(Player player) {
        String youId = player.id;
        boolean isDrawer = drawerId != null && youId.equals(drawerId);
        boolean reveal = PHASE_TURN_END.equals(phase) || PHASE_GAME_END.equals(phase);
        String wordDisplay = "";
        if (word != null) {
            wordDisplay = (isDrawer || reveal) ? word.word().toUpperCase(Locale.ROOT) : buildMask();
        }
        ArrayNode choices = null;
        if (PHASE_CHOOSING.equals(phase) && isDrawer) {
            choices = Json.arr();
            for (Words.Word c : wordChoices) {
                ObjectNode item = choices.addObject();
                item.put("word", c.word());
                item.put("diff", c.diff());
            }
        }
        ArrayNode playerNodes = Json.arr();
        for (Player p : players.values()) {
            ObjectNode pn = playerNodes.addObject();
            pn.put("id", p.id);
            pn.put("name", p.name);
            pn.put("avatar", p.avatar);
            pn.put("color", p.color);
            pn.put("score", p.score);
            pn.put("isHost", hostId != null && p.id.equals(hostId));
            pn.put("guessed", p.guessed);
            boolean drawing = p.id.equals(drawerId)
                    && (PHASE_CHOOSING.equals(phase) || PHASE_DRAWING.equals(phase) || PHASE_TURN_END.equals(phase));
            pn.put("drawing", drawing);
        }
        ObjectNode state = Json.obj();
        state.put("code", code);
        state.put("isPublic", isPublic);
        state.put("phase", phase);
        state.put("youId", youId);
        state.put("gameId", gameId);
        if (hostId == null) state.putNull("hostId");
        else state.put("hostId", hostId);
        ObjectNode settings = state.putObject("settings");
        settings.put("rounds", rounds);
        settings.put("drawTime", drawTime);
        state.set("players", playerNodes);
        state.put("round", round);
        state.put("totalRounds", rounds);
        state.put("turnIndex", turnIndex);
        state.put("totalTurns", totalTurns);
        if (drawerId == null) state.putNull("drawerId");
        else state.put("drawerId", drawerId);
        state.put("wordDisplay", wordDisplay);
        if (choices == null) state.putNull("wordChoices");
        else state.set("wordChoices", choices);
        ObjectNode turn = state.putObject("turn");
        turn.put("timeLeft", currentTimeLeft());
        turn.put("totalTime", phaseTotalTime());
        if (turnEndReason == null) turn.putNull("reason");
        else turn.put("reason", turnEndReason);
        if (PHASE_GAME_END.equals(phase) && results != null) state.set("results", results);
        else state.putNull("results");
        return state;
    }

    private boolean maybeRevealHint(long now) {
        long totalMs = drawTime * 1000L;
        long elapsed = totalMs - (deadline - now);
        boolean revealedAny = false;
        while (hintCount < HINT_FRACTIONS.length && elapsed >= totalMs * HINT_FRACTIONS[hintCount]) {
            hintCount++;
            if (revealOneLetter()) revealedAny = true;
        }
        return revealedAny;
    }

    private boolean revealOneLetter() {
        if (word == null) return false;
        String w = word.word();
        List<Integer> hidden = new ArrayList<>();
        for (int i = 0; i < w.length(); i++) {
            if (isAlphaNum(w.charAt(i)) && !revealed.contains(i)) hidden.add(i);
        }
        if (hidden.size() <= 1) return false;
        int pick = hidden.get(ThreadLocalRandom.current().nextInt(hidden.size()));
        revealed.add(pick);
        return true;
    }

    void tick() {
        if (deadline == null) return;
        long now = System.currentTimeMillis();
        if (now >= deadline) {
            deadline = null;
            if (PHASE_CHOOSING.equals(phase)) {
                if (!wordChoices.isEmpty()) {
                    Words.Word choice = wordChoices.get(ThreadLocalRandom.current().nextInt(wordChoices.size()));
                    if (choice != null && drawerId != null) pickWord(drawerId, choice.word());
                }
            } else if (PHASE_DRAWING.equals(phase)) {
                endTurn("timeUp", null);
            } else if (PHASE_TURN_END.equals(phase)) {
                turnIndex++;
                beginTurn();
            }
            return;
        }
        int left = (int) Math.max(0, Math.ceil((deadline - now) / 1000.0));
        boolean changed = false;
        if (lastLeft == null || left != lastLeft) {
            lastLeft = left;
            changed = true;
        }
        if (PHASE_DRAWING.equals(phase) && maybeRevealHint(now)) changed = true;
        if (changed) broadcastState();
    }
}
