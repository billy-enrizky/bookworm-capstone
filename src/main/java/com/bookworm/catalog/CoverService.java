package com.bookworm.catalog;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class CoverService {

    public String svg(Book book) {
        String title = escape(book.getTitle());
        String author = escape(book.getAuthor().getName());
        List<String> lines = wrap(book.getTitle(), 14);
        List<String> authorLines = wrap(book.getAuthor().getName(), 22);
        StringBuilder text = new StringBuilder();
        int startY = 210 - Math.max(0, (lines.size() - 2) * 26);
        for (int i = 0; i < lines.size(); i++) {
            text.append("<text x=\"200\" y=\"").append(startY + i * 58)
                    .append("\" text-anchor=\"middle\" font-family=\"IBM Plex Sans, sans-serif\" font-weight=\"600\" font-size=\"40\" fill=\"")
                    .append(book.getCoverFg()).append("\">").append(escape(lines.get(i))).append("</text>");
        }
        for (int i = 0; i < authorLines.size(); i++) {
            text.append("<text x=\"200\" y=\"").append(500 + i * 30)
                    .append("\" text-anchor=\"middle\" font-family=\"IBM Plex Sans, sans-serif\" font-size=\"22\" letter-spacing=\"2\" fill=\"")
                    .append(book.getCoverFg()).append("\">").append(escape(authorLines.get(i).toUpperCase())).append("</text>");
        }
        String format = book.getFormat().toUpperCase();
        return """
                <svg xmlns="http://www.w3.org/2000/svg" width="400" height="600" viewBox="0 0 400 600" role="img" aria-label="%s by %s">
                  <title>%s</title>
                  <rect width="400" height="600" fill="%s"/>
                  <circle cx="330" cy="90" r="110" fill="%s" opacity="0.9"/>
                  <rect x="28" y="28" width="344" height="544" fill="none" stroke="%s" stroke-width="3" opacity="0.55"/>
                  <rect x="28" y="470" width="120" height="4" fill="%s"/>
                  %s
                  <text x="200" y="548" text-anchor="middle" font-family="IBM Plex Sans, sans-serif" font-size="16" letter-spacing="3" fill="%s" opacity="0.8">%s</text>
                </svg>
                """.formatted(escape(book.getTitle()), escape(book.getAuthor().getName()), title,
                book.getCoverBg(), book.getCoverAccent(), book.getCoverFg(), book.getCoverAccent(), text, book.getCoverFg(), format);
    }

    private static List<String> wrap(String value, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : value.split("\\s+")) {
            if (current.length() > 0 && current.length() + 1 + word.length() > width) {
                lines.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) current.append(' ');
            current.append(word);
        }
        if (current.length() > 0) lines.add(current.toString());
        if (lines.size() > 6) return lines.subList(0, 6);
        return lines;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
