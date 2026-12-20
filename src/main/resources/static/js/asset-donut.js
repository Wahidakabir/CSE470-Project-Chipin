// Feature 5: draws a donut chart of each member's ownership share on the /assets page.
// Reads the hidden <span class="d-owner"> elements the server filled in, then replaces them with a chart.
(function () {
    var SVG_NS = 'http://www.w3.org/2000/svg';
    var COLOURS = ['#6c5ce7', '#00b894', '#fdcb6e', '#e17055', '#0984e3', '#e84393', '#636e72', '#a29bfe'];
    var SIZE = 120, RADIUS = 46, STROKE = 20;

    function svgEl(name, attrs) {
        var node = document.createElementNS(SVG_NS, name);
        for (var key in attrs) node.setAttribute(key, attrs[key]);
        return node;
    }

    function readOwners(box) {
        var owners = [];
        box.querySelectorAll('.d-owner').forEach(function (s) {
            var share = Number(s.dataset.share);
            if (share > 0) owners.push({ name: s.dataset.name, share: share });
        });
        return owners;
    }

    function build(box) {
        var owners = readOwners(box);
        if (owners.length === 0) return;

        var total = owners.reduce(function (sum, o) { return sum + o.share; }, 0);
        var circumference = 2 * Math.PI * RADIUS;
        var summary = owners.map(function (o) { return o.name + ' ' + o.share.toFixed(1) + '%'; }).join(', ');

        var svg = svgEl('svg', { viewBox: '0 0 ' + SIZE + ' ' + SIZE, 'class': 'donut-svg', role: 'img', 'aria-label': 'Ownership shares: ' + summary });
        var ring = svgEl('g', { transform: 'rotate(-90 ' + SIZE / 2 + ' ' + SIZE / 2 + ')', fill: 'none', 'stroke-width': STROKE });
        var offset = 0;
        owners.forEach(function (o, i) {
            var length = (o.share / total) * circumference;
            ring.appendChild(svgEl('circle', {
                cx: SIZE / 2, cy: SIZE / 2, r: RADIUS,
                stroke: COLOURS[i % COLOURS.length],
                'stroke-dasharray': length + ' ' + (circumference - length),
                'stroke-dashoffset': -offset
            }));
            offset += length;
        });
        svg.appendChild(ring);

        var legend = document.createElement('ul');
        legend.className = 'donut-legend';
        owners.forEach(function (o, i) {
            var item = document.createElement('li');
            var dot = document.createElement('span');
            dot.className = 'donut-dot';
            dot.style.background = COLOURS[i % COLOURS.length];
            item.appendChild(dot);
            item.appendChild(document.createTextNode(o.name + ' '));
            var pct = document.createElement('strong');
            pct.textContent = o.share.toFixed(1) + '%';
            item.appendChild(pct);
            legend.appendChild(item);
        });

        box.textContent = '';
        box.appendChild(svg);
        box.appendChild(legend);
    }

    document.querySelectorAll('.owner-donut').forEach(build);
})();
