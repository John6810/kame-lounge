package local.kame.cinema;

import java.util.*;

/** Counts distinct published works per platform, never account or playback connections. */
final class Diagnostic25 {
  static int[] counts(List<Home.Item> library) {
    int[] total = new int[4];
    for (Home.Item card : library) {
      int present = 0;
      for (Home.Item item : card.sources) {
        if (Home.J.equals(item.pkg)) present |= 1;
        if (Home.C.equals(item.pkg)) present |= 2;
        if (Home.A.equals(item.pkg)) present |= 4;
        if (!item.filterGenre().replace(",", "").replace(";", "").trim().isEmpty()) present |= 8;
      }
      for (int i = 0; i < total.length; i++) if ((present & (1 << i)) != 0) total[i]++;
    }
    return total;
  }

  private static String published(Home h, int n) {
    if (h.loading) return "Chargement…";
    if (h.blocked && n == 0) return "Lecture à vérifier";
    return (n == 0 ? "Aucun titre" : n + (n == 1 ? " titre" : " titres")) + (h.blocked ? " · partiel" : "");
  }

  static void draw(Home h, Home.Screen s, String hdmi) {
    int[] stats = counts(h.library);
    String[] fields = {"Service Home", "Dernier retour Home", "Afficher au réveil",
      "Dernier retour au réveil", "Entrées TV", "Cache en mémoire",
      "Catalogue", "Avec un genre", "Jellyfin", "Crunchyroll", "ADN", "Listes à vérifier"};
    String[] values = {h.status, HomeStatus.lastReturn(h), h.option(Home.WAKE) ? "Oui" : "Non",
      HomeStatus.lastWake(h), hdmi, h.images.status(),
      h.blocked ? "Lecture incomplète" : published(h, h.library.size()),
      h.loading ? "Chargement…" : stats[3] + " sur " + h.library.size(),
      published(h,stats[0]), published(h,stats[1]), published(h,stats[2]),
      h.review.count() == 0 ? "À jour" : h.review.count() + " en attente"};
    s.txt(Brand.NAME + "    /    " + h.profileName(h.profile), 80, 60, 17, s.gold, 960);
    s.txt(Brand.DIAGNOSTIC, 78, 118, 38, s.white, 1094);
    s.txt("Accueil et entrées", 80, 171, 21, s.white, 530);
    s.txt("Titres publiés sur la TV", 653, 171, 21, s.white, 535);
    for (int i=0; i<fields.length; i++) {
      int x=80 + 573*(i/6), y=195 + 57*(i%6);
      s.box(x,y,547,49,11,s.panel);
      s.txt(fields[i],x+16,y+31,18,s.white,245);
      s.txt(values[i],x+269,y+31,18,s.gold,266);
      s.access.add(4700+i, Home.join(fields[i],values[i]),x,y,547,49,false,null);
    }
    String note = "Un retour confirmé indique que " + Brand.NAME + " a reçu la demande et a repris la main. Le catalogue dépend des titres publiés par les applications.";
    s.lines(note,82,568,1108,17,2);
    s.box(80,620,242,48,11,s.gold);
    s.txt("Fermer",161,652,20,s.ink,151);
    s.access.add(4712,Home.join("Fermer",note),80,620,242,48,true,
      () -> {if (h.options.mode == Options24.HEALTH) {h.options.mode=0; h.refresh();}});
  }
}
