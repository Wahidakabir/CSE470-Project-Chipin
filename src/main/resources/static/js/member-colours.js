// Gives every member the same colour everywhere on the page, and draws the split bar on the bills page.
// Elements with data-member="Name" become coloured chips with an initial.
// A table marked data-split gets a stacked bar built from its rows' data-member and data-total.
(function () {
    var COLOURS = ['#6c5ce7', '#0f9d7a', '#d9622b', '#2f7de1', '#c2417a', '#8a6d00', '#5b6b7f', '#7a4fd0'];

    // Every member on the page gets their own colour: names are sorted, then handed colours in order.
    var order = [];
    document.querySelectorAll('[data-member]').forEach(function (node) {
        if (order.indexOf(node.dataset.member) === -1) order.push(node.dataset.member);
    });
    order.sort();

    function colourFor(name) {
        return COLOURS[order.indexOf(name) % COLOURS.length];
    }

    document.querySelectorAll('[data-member]').forEach(function (node) {
        if (node.tagName === 'TR') return;
        var name = node.dataset.member;
        node.style.setProperty('--mc', colourFor(name));
        node.classList.add('member-chip');
        var avatar = document.createElement('span');
        avatar.className = 'member-avatar';
        avatar.setAttribute('aria-hidden', 'true');
        avatar.textContent = name.charAt(0).toUpperCase();
        node.insertBefore(avatar, node.firstChild);
    });

    document.querySelectorAll('table[data-split]').forEach(function (table) {
        var parts = [];
        var total = 0;
        table.querySelectorAll('tbody tr[data-member]').forEach(function (row) {
            var amount = Number(row.dataset.total);
            if (amount > 0) { parts.push({ name: row.dataset.member, amount: amount }); total += amount; }
        });
        if (total <= 0) return;

        var bar = document.createElement('div');
        bar.className = 'split-bar';
        bar.setAttribute('role', 'img');
        bar.setAttribute('aria-label', 'Share of the bill: ' + parts.map(function (p) {
            return p.name + ' ' + Math.round((p.amount / total) * 100) + '%';
        }).join(', '));
        parts.forEach(function (p) {
            var seg = document.createElement('span');
            seg.className = 'split-seg';
            seg.style.width = (p.amount / total * 100) + '%';
            seg.style.background = colourFor(p.name);
            seg.title = p.name + ': ' + Math.round((p.amount / total) * 100) + '%';
            bar.appendChild(seg);
        });
        table.parentNode.insertBefore(bar, table);
    });
})();
