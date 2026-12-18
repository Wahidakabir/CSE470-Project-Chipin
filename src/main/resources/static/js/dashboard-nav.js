(function () {
  "use strict";

  function initGreeting() {
    const greetingEl = document.getElementById("greeting");
    if (!greetingEl) return;
    const hour = new Date().getHours();
    greetingEl.textContent =
      hour < 12 ? "Good morning," : hour < 18 ? "Good afternoon," : "Good evening,";
  }

  function cleanEncodingArtifacts() {
    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    const fixes = [
      ["à§³", "৳"],
      ["Â·", "·"],
      ["â€”", "—"],
      ["â€“", "–"]
    ];
    let node;
    while ((node = walker.nextNode())) {
      let val = node.nodeValue;
      if (!val) continue;
      let changed = false;
      for (const [bad, good] of fixes) {
        if (val.includes(bad)) {
          val = val.split(bad).join(good);
          changed = true;
        }
      }
      if (changed) node.nodeValue = val;
    }
  }

  function initFeatureNavigator() {
    const searchInput =
      document.getElementById("search") ||
      document.querySelector(
        'input[type="search"], input[placeholder*="feature" i], input[placeholder*="Find" i]'
      );

    const chips = Array.from(
      document.querySelectorAll(
        "#chips button, .chip, .filter-pill, .category-pill, [data-section]"
      )
    ).filter((el) => !el.closest(".sidebar"));

    const groups = Array.from(
      document.querySelectorAll("section.group, section.feature-section, .category-section")
    );
    const cards = Array.from(
      document.querySelectorAll(".feature, .feature-card, .feature-grid > a")
    );
    const emptyEl = document.getElementById("empty");

    let activeSection = "all";

    function normalizeKey(el) {
      const raw = (
        el.getAttribute("data-section") ||
        el.getAttribute("data-category") ||
        el.textContent ||
        ""
      )
        .trim()
        .toLowerCase();
      return raw || "all";
    }

    function applyFilter() {
      const q = (searchInput ? searchInput.value : "").trim().toLowerCase();
      let totalShown = 0;

      if (groups.length > 0) {
        groups.forEach((group) => {
          const groupTitle = (group.getAttribute("data-group") || "").trim().toLowerCase();
          const inSection = activeSection === "all" || groupTitle === activeSection;
          const groupCards = Array.from(
            group.querySelectorAll(".feature, .feature-card, .feature-grid > a")
          );
          let visibleInGroup = 0;

          groupCards.forEach((card) => {
            const haystack = (
              card.getAttribute("data-search") ||
              card.textContent ||
              ""
            ).toLowerCase();
            const match = inSection && (!q || haystack.includes(q));

            card.hidden = !match;
            card.classList.toggle("is-hidden", !match);
            if (match) {
              card.classList.remove("is-filtered-in");
              void card.offsetWidth;
              card.classList.add("is-filtered-in");
              visibleInGroup++;
            } else {
              card.classList.remove("is-filtered-in");
            }
          });

          group.hidden = visibleInGroup === 0;
          group.classList.toggle("is-hidden", visibleInGroup === 0);
          totalShown += visibleInGroup;
        });
      } else {
        cards.forEach((card) => {
          const cat = (card.getAttribute("data-category") || "").trim().toLowerCase();
          const haystack = (
            card.getAttribute("data-search") ||
            card.textContent ||
            ""
          ).toLowerCase();
          const match =
            (activeSection === "all" || cat === activeSection) &&
            (!q || haystack.includes(q));
          card.hidden = !match;
          card.classList.toggle("is-hidden", !match);
          if (match) totalShown++;
        });
      }

      if (emptyEl) {
        emptyEl.hidden = totalShown !== 0;
      }
    }

    chips.forEach((chip) => {
      const key = normalizeKey(chip);
      if (key === "all") {
        chip.classList.add("active", "is-on");
        chip.setAttribute("aria-pressed", "true");
      }

      chip.addEventListener("click", (e) => {
        if (
          chip.tagName === "A" &&
          chip.getAttribute("href") &&
          !chip.getAttribute("href").startsWith("#")
        ) {
          return;
        }
        e.preventDefault();
        activeSection = key;

        chips.forEach((c) => {
          const isMatch = normalizeKey(c) === activeSection;
          c.classList.toggle("active", isMatch);
          c.classList.toggle("is-on", isMatch);
          c.setAttribute("aria-pressed", String(isMatch));
        });

        applyFilter();
      });
    });

    if (searchInput) {
      searchInput.addEventListener("input", applyFilter);
      searchInput.addEventListener("keydown", (e) => {
        if (e.key === "Escape") {
          searchInput.value = "";
          applyFilter();
        }
      });
    }

    document.addEventListener("keydown", (e) => {
      if (
        e.key === "/" &&
        searchInput &&
        document.activeElement &&
        document.activeElement.tagName !== "INPUT" &&
        document.activeElement.tagName !== "SELECT" &&
        document.activeElement.tagName !== "TEXTAREA"
      ) {
        e.preventDefault();
        searchInput.focus();
      }
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    cleanEncodingArtifacts();
    initGreeting();
    initFeatureNavigator();
  });
})();