package space.thelym.onda;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Lyrics {
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,4}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");
    final long ms;
    final String text;

    Lyrics(long ms, String text) { this.ms = ms; this.text = text; }

    static List<Lyrics> parse(String lrc) {
        List<Lyrics> lines = new ArrayList<>();
        for (String line : lrc.split("\\r?\\n")) {
            Matcher match = TIME.matcher(line);
            String words = match.replaceAll("").trim();
            if (words.isEmpty()) continue;
            match.reset();
            while (match.find()) {
                String frac = match.group(3);
                long ms = Long.parseLong(match.group(1))*60000 + Long.parseLong(match.group(2))*1000;
                if (frac != null) ms += Integer.parseInt((frac+"000").substring(0,3));
                lines.add(new Lyrics(ms, words));
            }
        }
        lines.sort(Comparator.comparingLong(line -> line.ms));
        return lines;
    }
}
