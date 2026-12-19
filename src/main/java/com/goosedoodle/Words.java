package com.goosedoodle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class Words {
    record Word(String word, int diff) {
    }

    private static final String[] EASY = {
            "cat", "dog", "fish", "bird", "duck", "frog", "bee", "cow",
            "pig", "horse", "sheep", "mouse", "rabbit", "turtle", "snail", "whale",
            "shark", "crab", "star", "moon", "sun", "cloud", "rain", "snow",
            "tree", "flower", "leaf", "apple", "banana", "orange", "grapes", "pizza",
            "burger", "cake", "cookie", "donut", "egg", "bread", "milk", "coffee",
            "house", "door", "window", "key", "chair", "table", "bed", "lamp",
            "book", "pencil", "clock", "hat", "shoe", "sock", "shirt", "glasses",
            "car", "bus", "boat", "train", "plane", "bike", "rocket", "robot",
            "ghost", "crown", "heart", "ball", "balloon", "gift", "map", "castle",
            "sword", "shield", "drum", "bell", "kite", "tent", "ladder", "bucket",
            "candle", "mirror", "spider", "ladybug", "mushroom", "rainbow", "snowman", "ice cream"
    };

    private static final String[] MEDIUM = {
            "astronaut", "volcano", "cactus", "pineapple", "watermelon", "cupcake", "popcorn", "sandwich",
            "piano", "umbrella", "backpack", "suitcase", "camera", "headphones", "sunglasses", "toothbrush",
            "pillow", "blanket", "shovel", "scarecrow", "campfire", "waterfall", "lighthouse", "windmill",
            "bridge", "tunnel", "fountain", "statue", "skateboard", "surfboard", "bicycle", "scooter",
            "tractor", "helicopter", "submarine", "sailboat", "telescope", "microscope", "magnet", "battery",
            "flashlight", "trophy", "medal", "piggy bank", "treasure chest", "pirate ship", "birdhouse", "treehouse",
            "milkshake", "pancake", "waffle", "hot dog", "taco", "sushi", "octopus", "jellyfish",
            "seahorse", "starfish", "hedgehog", "squirrel", "raccoon", "kangaroo", "koala", "panda",
            "flamingo", "parrot", "peacock", "chameleon", "crocodile", "dinosaur", "dragon", "unicorn",
            "mermaid", "wizard", "pirate", "knight", "ninja", "detective", "firefighter", "chef",
            "artist", "farmer", "dentist", "superhero", "alien", "vampire", "zombie", "fairy",
            "genie", "santa", "reindeer", "gingerbread", "snow globe", "paper plane", "yo-yo", "puzzle",
            "dice", "chess", "domino", "guitar"
    };

    private static final String[] HARD = {
            "roller coaster", "hot air balloon", "ferris wheel", "shooting star", "solar system", "black hole", "time machine", "lava lamp",
            "fire extinguisher", "rubber duck", "teddy bear", "rocking horse", "jack-o-lantern", "easter egg", "birthday cake", "cotton candy",
            "candy cane", "gingerbread house", "ice cream truck", "fire truck", "garbage truck", "monster truck", "race car", "food truck",
            "double-decker bus", "space shuttle", "space station", "flying saucer", "remote control", "game controller", "board game", "playing cards",
            "microphone", "boombox", "gramophone", "accordion", "saxophone", "violin", "trumpet", "harp",
            "tambourine", "chandelier", "hourglass", "compass", "magnifying glass", "binoculars", "stethoscope", "wheelchair",
            "traffic light", "fire hydrant", "parking meter", "vending machine", "shopping cart", "washing machine", "laundry basket", "sewing machine",
            "rocking chair", "bean bag", "bunk bed", "bookshelf", "wardrobe", "microwave", "toaster", "blender",
            "teapot", "frying pan", "rolling pin", "mixing bowl", "fountain pen", "scroll", "pirate hat", "eye patch",
            "anchor", "shipwreck", "message in a bottle", "desert island", "palm tree", "sandcastle", "igloo", "sleeping bag",
            "hiking boot", "rope bridge", "ski lift", "cable car", "gondola", "jet ski", "scuba diver", "fishing rod",
            "beehive", "anthill", "spider web", "cocoon", "venus flytrap", "sunflower", "bonsai tree", "lily pad",
            "lotus flower", "four-leaf clover", "dandelion", "tumbleweed", "tornado", "thunderstorm", "snowflake", "icicle",
            "stalactite", "geyser"
    };

    private static final List<Word> ALL;
    private static final List<Word>[] BY_DIFF;

    static {
        List<Word> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String[][] lists = {EASY, MEDIUM, HARD};
        for (int d = 0; d < 3; d++) {
            for (String word : lists[d]) {
                String key = normalize(word);
                if (key.isEmpty() || seen.contains(key)) continue;
                seen.add(key);
                all.add(new Word(word, d + 1));
            }
        }
        ALL = Collections.unmodifiableList(all);
        @SuppressWarnings("unchecked")
        List<Word>[] byDiff = new List[4];
        for (int d = 1; d <= 3; d++) {
            List<Word> list = new ArrayList<>();
            for (Word w : ALL) if (w.diff() == d) list.add(w);
            byDiff[d] = Collections.unmodifiableList(list);
        }
        BY_DIFF = byDiff;
    }

    private Words() {
    }

    static String normalize(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    static List<Word> all() {
        return ALL;
    }

    static List<Word> byDiff(int diff) {
        return BY_DIFF[diff];
    }
}
