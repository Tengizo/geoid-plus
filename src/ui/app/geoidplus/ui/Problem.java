package app.geoidplus.ui;

import java.nio.file.AccessDeniedException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns an exception into what happened and what to do about it. */
final class Problem {

    final String title;
    final String advice;
    final boolean cancelled;

    private Problem(String title, String advice, boolean cancelled) {
        this.title = title;
        this.advice = advice;
        this.cancelled = cancelled;
    }

    private static Problem of(String title, String advice) {
        return new Problem(title, advice, false);
    }

    static Problem from(Throwable error) {
        StringBuilder names = new StringBuilder();
        StringBuilder texts = new StringBuilder();
        Throwable t = error;
        for (int depth = 0; t != null && depth < 12; depth++, t = t.getCause()) {
            names.append(t.getClass().getSimpleName()).append(' ');
            texts.append(t.getMessage()).append(' ').append(t.getLocalizedMessage()).append(' ');
            if (t instanceof AccessDeniedException) {
                return of("ფაილი ამ საქაღალდეში ვერ ჩაიწერა", "აირჩიე სხვა საქაღალდე და სცადე თავიდან.");
            }
        }
        return from(names.toString(), texts.toString(), error.getLocalizedMessage());
    }

    static Problem from(String names, String texts, String fallback) {
        String low = texts.toLowerCase();
        if (names.contains("ClosedCHV") || texts.contains("უარყოფილია მომხმარებლის") || low.contains("cancelled by user")) {
            return new Problem("გაუქმებულია", "PIN არ შეყვანილა და ცდა არ დახარჯულა.", true);
        }
        if (!texts.contains("PUK") && (names.contains("InvalidPIN") || texts.contains("არასწორი PIN") || texts.contains("არასწორია. დარჩენილია"))) {
            Matcher left = Pattern.compile("დარჩენილია (\\d+)").matcher(texts);
            return of("PIN არასწორია", (left.find() ? "დარჩენილია " + left.group(1) + " ცდა. " : "")
                + "ცდების ამოწურვის შემდეგ PIN დაიბლოკება.");
        }
        if (names.contains("ArrayIndexOutOfBounds")) {
            return of("PIN-ის სიგრძე არასწორია", "ხელმოწერას PIN3 სჭირდება, შესვლასა და ბარათის დეტალებს კი PIN1.");
        }
        if (names.contains("UnknownHost") || names.contains("ConnectException") || names.contains("SocketTimeout")
            || names.contains("NoRouteToHost")) {
            return of("სერვერს ვერ დავუკავშირდი", "შეამოწმე ინტერნეტი და სცადე თავიდან.");
        }
        if (low.contains("scard_w_removed_card") || low.contains("scard_e_no_smartcard") || low.contains("card has been removed")
            || names.contains("CardNotPresent")) {
            return of("ბარათი ამოღებულია", "ჩადე ბარათი და სცადე თავიდან.");
        }
        if (low.contains("scard_e_sharing_violation") || low.contains("exclusive")) {
            return of("ბარათს სხვა პროგრამა იყენებს", "დახურე ოფიციალური Georgian ID Card აპი და სცადე თავიდან.");
        }
        if (names.contains("InvalidPassword") || low.contains("encrypted")) {
            return of("ეს PDF პაროლითაა დაცული", "მოხსენი პაროლი და მერე მოაწერე ხელი.");
        }
        if (low.contains("overlaps with an existing annotation")) {
            return of("აქ უკვე არის სხვა ხელმოწერა", "ხილული ხელმოწერისთვის სხვა ადგილი აირჩიე.");
        }
        if (low.contains("already extended with lta")) {
            return of("ამ PDF-ს ხელს ვეღარ მოაწერ", "ის უკვე საარქივო (LTA) ხელმოწერითაა დახურული.");
        }
        return of("ვერ მოხერხდა", fallback == null || fallback.isBlank() ? "სცადე თავიდან." : fallback);
    }
}
