"use strict";
// Charts built from the rows of a results CSV.
// The page defines $(id), el(tag, attrs, ...children) and col(name), and has the elements #charts and #tip.

const SVG_NS = "http://www.w3.org/2000/svg";
const SERIES = { format: { name: "Format valid", color: "var(--series-1)" }, spec: { name: "Meets specification", color: "var(--series-2)" } };

function svg(tag, attrs = {}, ...children) {
  const e = document.createElementNS(SVG_NS, tag);
  for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v);
  for (const c of children) e.append(c instanceof Node ? c : document.createTextNode(String(c)));
  return e;
}

/** What the charts need from a row of the CSV. */
function describeRun(values) {
  const get = (name) => values[col(name)] ?? "";
  const rules = [...get("validation").matchAll(/(\S+) \[success=(true|false) - (.*?) \](?=\s*(?:\S+ \[success=|$))/gs)]
    .map(m => ({ name: m[1], ok: m[2] === "true", message: m[3] }));
  const rule = (name) => rules.find(r => r.name === name)?.message ?? "";
  const expectedGot = (message) => {
    const match = /Expected (\d+) got (\d+)/.exec(message);
    return match ? { expected: +match[1], got: +match[2] } : null;
  };
  const referencesGot = /Got (\d+)/.exec(rule("ReferenceCount"));
  const reference = expectedGot(rule("ReferenceCount"));
  const instance = expectedGot(rule("InstanceCount"));
  // accepts both "2/5" and "2 of 5"
  const classesUsed = /classes used=(\d+)(?:\/| of )(\d+)/.exec(rule("ClassDistribution"));
  const attributesFilled = /Filled (\d+) of (\d+)/.exec(rule("OptionalAttributeCoverage"));
  const referencesFilled = /Filled (\d+) of (\d+)/.exec(rule("ReferenceCoverage"));
  const distribution = /class distribution=([\d.]+)/.exec(rule("ModelStructure"));
  const depth = /depth=(\d+)/.exec(rule("ModelStructure"));
  // A share of nothing is not 0: a model with no optional attribute has no value here
  const coverage = (filled) => filled && +filled[2] > 0 ? 100 * +filled[1] / +filled[2] : null;
  const number = (name) => get(name).trim() === "" ? null : +get(name);
  const requested = /_is(\d+)_/.exec(get("id"));
  return {
    id: get("id"), metamodel: get("metamodelName"), provider: get("llmProvider"), model: get("llmModelName"),
    // The instances requested, from the run ID: runs of different sizes are different experiments
    instancesRequested: requested ? +requested[1] : null,
    input: get("metamodelFormat"), output: get("modelFormat"),
    valid: get("formatValid") === "true", ok: get("meetsSpecification") === "true",
    // The LLM call gave no response (timeout or API error): only the charts of these calls count it
    noResponse: get("formatValid") !== "true" && number("totalTokens") === null && get("errorMessage").trim() !== "",
    timedOut: get("formatValid") !== "true" && number("totalTokens") === null && /tim(?:ed|e)[ -]?out/i.test(get("errorMessage")),
    durationMs: +get("durationMs") || 0,
    inputTokens: number("inputTokens"), outputTokens: number("outputTokens"), totalTokens: number("totalTokens"),
    rules, instance, reference,
    references: reference ? reference.got : referencesGot ? +referencesGot[1] : null,
    classes: classesUsed ? +classesUsed[1] : null,
    concreteClasses: classesUsed ? +classesUsed[2] : null,
    optionalAttributes: attributesFilled ? +attributesFilled[1] : null,
    fillableAttributes: attributesFilled ? +attributesFilled[2] : null,
    // Of the classes a model could use: as many as it has instances, in a metamodel with more classes
    classCoverage: classesUsed && instance ? 100 * +classesUsed[1] / Math.max(1, Math.min(instance.got, +classesUsed[2])) : null,
    classDistribution: distribution ? +distribution[1] : null,
    depth: depth ? +depth[1] : null,
    referenceCoverage: coverage(referencesFilled),
    attributeCoverage: coverage(attributesFilled),
  };
}

// ==========================
// Chart forms
// ==========================

function compact(value) {
  if (Math.abs(value) >= 1e6) return +(value / 1e6).toFixed(1) + "M";
  if (Math.abs(value) >= 1e4) return +(value / 1e3).toFixed(1) + "K";
  return value.toLocaleString();
}

function percent(value) {
  return value.toFixed(1) + "%";
}

function chartCard(title, subtitle, content, table) {
  const card = el("article", { class: "chart" }, el("h4", {}, title));
  if (subtitle) card.append(el("p", {}, subtitle));
  card.append(content);
  if (table) card.append(dataTable(table));
  return card;
}

/** The values of a chart as a table: the chart's accessible twin. */
function dataTable({ headers, rows: tableRows }) {
  return el("details", {}, el("summary", {}, "Show data"),
    el("div", { class: "table-wrap" }, el("table", {},
      el("thead", {}, el("tr", {}, ...headers.map(h => el("th", {}, h)))),
      el("tbody", {}, ...tableRows.map(row => el("tr", {}, ...row.map(v => el("td", {}, v))))))));
}

function emptyChart(title, message) {
  return chartCard(title, null, el("p", {}, message));
}

/**
 * Horizontal bars, one or two per group, from a single baseline.
 * One group is a number, not a chart: it is shown as a figure per series.
 *
 * @param groups [{ label, values: [number per series], texts: [text per series], runs }]
 * @param max    the value of a full bar
 */
function barChart(title, subtitle, series, groups, max) {
  if (!groups.length) return emptyChart(title, "No data.");
  if (groups.length === 1) {
    const figures = el("div", { class: "figures" }, ...series.map((s, i) =>
      el("div", { class: "figure" }, el("b", {}, groups[0].texts[i]), el("span", {}, s.name))));
    return chartCard(title, (subtitle ? subtitle + " · " : "") + groups[0].label, figures);
  }
  const content = el("div", {});
  if (series.length > 1) content.append(barLegend(series));
  content.append(barRows(series, groups, max));
  return chartCard(title, subtitle, content, {
    headers: ["Group", ...series.map(s => s.name), "Runs"],
    rows: groups.map(g => [g.label, ...g.texts, g.runs]),
  });
}

function barLegend(series) {
  return el("div", { class: "legend" }, ...series.map(s =>
    el("span", {}, el("i", { style: "background:" + s.color }), s.name)));
}

function barRows(series, groups, max) {
  return el("div", { class: "bars" }, ...groups.map(group =>
    el("div", { class: "bar-row" }, el("div", { class: "bar-label" }, group.label),
      el("div", { class: "bar-lines" }, ...series.map((s, i) =>
        el("div", { class: "bar-line" },
          el("div", { class: "bar-track" }, group.values[i] > 0
            ? el("div", { class: "bar", style: "width:" + Math.min(100, 100 * group.values[i] / max) + "%;background:" + s.color })
            : ""),
          el("div", { class: "bar-value" }, group.texts[i])))))));
}

/** Clean ticks that include the minimum and the maximum; only whole numbers for values that are counts. */
function ticks(min, max, wholeNumbers = false, count = 4) {
  if (max === min) max = min + 1;
  const rough = (max - min) / count;
  const power = 10 ** Math.floor(Math.log10(rough));
  const candidate = [1, 2, 5, 10].map(m => m * power).find(s => s >= rough);
  const step = wholeNumbers ? Math.max(1, candidate) : candidate;
  const values = [];
  for (let v = Math.floor(min / step) * step; ; v += step) {
    values.push(+v.toFixed(6));
    if (v >= max) break;
  }
  return values;
}

/** The empty plot of a chart: hairline grid and axes on one scale per direction. */
function plotFrame(xLabel, yLabel, xTicks, yTicks, xFormat) {
  const width = 560, height = 280;
  // top: room for the axis title and, under it, the label over a point at the maximum
  const margin = { left: 52, right: 14, top: 38, bottom: 46 };
  const plotWidth = width - margin.left - margin.right, plotHeight = height - margin.top - margin.bottom;
  const scale = (values, size, from) => (v) => from + size * (v - values[0]) / (values[values.length - 1] - values[0]);
  const x = scale(xTicks, plotWidth, margin.left);
  const y = (v) => margin.top + plotHeight - plotHeight * (v - yTicks[0]) / (yTicks[yTicks.length - 1] - yTicks[0]);
  const plot = svg("svg", { class: "plot", viewBox: `0 0 ${width} ${height}`, role: "img", "aria-label": yLabel + " by " + xLabel });
  plot.append(svg("text", { x: 0, y: 14 }, yLabel));
  for (const v of yTicks) {
    plot.append(svg("line", { x1: margin.left, x2: width - margin.right, y1: y(v), y2: y(v), stroke: v === yTicks[0] ? "var(--axis)" : "var(--border)" }));
    plot.append(svg("text", { class: "tick", x: margin.left - 8, y: y(v) + 4, "text-anchor": "end" }, compact(v)));
  }
  if (xFormat) {
    for (const v of xTicks) plot.append(svg("text", { class: "tick", x: x(v), y: margin.top + plotHeight + 18, "text-anchor": "middle" }, xFormat(v)));
  }
  plot.append(svg("text", { x: margin.left + plotWidth / 2, y: height - 8, "text-anchor": "middle" }, xLabel));
  return { plot, x, y, margin, plotWidth, plotHeight };
}

/** Columns with the number of runs per value (or range of values, past 40: each value counts here, 0 references above all). */
function histogram(title, subtitle, values, xLabel) {
  if (!values.length) return emptyChart(title, "No data: no run has this value.");
  const min = Math.min(...values), max = Math.max(...values);
  const binWidth = Math.max(1, Math.ceil((max - min + 1) / 40));
  const binCount = Math.floor((max - min) / binWidth) + 1;
  const counts = new Array(binCount).fill(0);
  for (const v of values) counts[Math.floor((v - min) / binWidth)]++;
  const binLabel = (i) => binWidth === 1 ? String(min + i) : (min + i * binWidth) + " to " + (min + i * binWidth + binWidth - 1);

  const frame = plotFrame(xLabel, "Runs", [0, binCount], ticks(0, Math.max(...counts), true));
  const band = frame.plotWidth / binCount;
  const barWidth = Math.min(24, band - 2);
  const base = frame.y(0);
  const labelEvery = Math.ceil(binCount / 10);
  counts.forEach((count, i) => {
    const center = frame.x(i) + band / 2;
    if (count > 0) {
      const top = frame.y(count), left = center - barWidth / 2, radius = Math.min(4, barWidth / 2, base - top);
      frame.plot.append(svg("path", {
        fill: SERIES.format.color,
        d: `M${left} ${base}V${top + radius}Q${left} ${top} ${left + radius} ${top}H${left + barWidth - radius}Q${left + barWidth} ${top} ${left + barWidth} ${top + radius}V${base}Z`,
      }));
      frame.plot.append(svg("rect", {
        class: "hit", x: frame.x(i), width: band, y: frame.margin.top, height: frame.plotHeight, tabindex: 0,
        "data-tip": xLabel + ": " + binLabel(i) + "\n" + count + (count === 1 ? " run" : " runs"),
      }));
    }
    if (i % labelEvery === 0) {
      frame.plot.append(svg("text", { class: "tick", x: center, y: base + 18, "text-anchor": "middle" }, min + i * binWidth));
    }
  });
  return chartCard(title, subtitle, frame.plot, {
    headers: [xLabel, "Runs"],
    rows: counts.map((count, i) => [binLabel(i), count]).filter(row => row[1] > 0),
  });
}

/**
 * Dots on two linear scales.
 *
 * @param points [{ x, y, tip, index }]; an index is printed beside its dot
 */
function scatter(xLabel, yLabel, points, xTicks, yTicks, xFormat) {
  const frame = plotFrame(xLabel, yLabel, xTicks, yTicks, xFormat);
  // the 2px ring keeps overlapping dots apart
  for (const p of points) {
    frame.plot.append(svg("circle", { cx: frame.x(p.x), cy: frame.y(p.y), r: 4, fill: SERIES.format.color, stroke: "var(--panel)", "stroke-width": 2 }));
  }
  // over the dots and, from left to right, above and below them in turn, so that neighbors do not collide
  points.filter(p => p.index).sort((a, b) => a.x - b.x).forEach((p, i) => {
    frame.plot.append(svg("text", { class: "index", x: frame.x(p.x), y: frame.y(p.y) + (i % 2 ? 19 : -9), "text-anchor": "middle" }, p.index));
  });
  // the larger circle is the hover target
  for (const p of points) {
    frame.plot.append(svg("circle", { class: "hit", cx: frame.x(p.x), cy: frame.y(p.y), r: 12, "data-tip": p.tip, tabindex: 0 }));
  }
  return frame.plot;
}

// ==========================
// The charts
// ==========================

/** Names in alphabetical order, numbers by value (is10 before is50 before is100), ignoring case. */
const byName = (a, b) => String(a).localeCompare(String(b), undefined, { numeric: true, sensitivity: "base" });

/**
 * The runs of each key, sorted by key: the order does not depend on the values, nor on the order of the rows, so it
 * stays the same when other instances requested or another model are chosen.
 */
function groupsBy(runs, keyOf) {
  const groups = new Map();
  for (const run of runs) {
    const key = keyOf(run);
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(run);
  }
  return [...groups].sort(([a], [b]) => byName(a, b)).map(([label, members]) => ({ label, runs: members }));
}

const share = (runs, condition) => 100 * runs.filter(condition).length / runs.length;

function ratesChart(title, runs, keyOf) {
  const groups = groupsBy(runs, keyOf).map(g => {
    const values = [share(g.runs, r => r.valid), share(g.runs, r => r.ok)];
    return { label: g.label, values, texts: values.map(percent), runs: g.runs.length };
  });
  return barChart(title, null, [SERIES.format, SERIES.spec], groups, 100);
}

const modelLabel = (r) => r.provider + "-" + r.model;

function successByModel(runs) {
  const groups = groupsBy(runs, modelLabel).map(g => {
    const value = share(g.runs, r => r.ok);
    return { label: g.label, values: [value], texts: [percent(value)], runs: g.runs.length };
  });
  return barChart("Success rate by model", "Runs that meet the specification", [SERIES.spec], groups, 100);
}

function durationByModel(runs) {
  const groups = groupsBy(runs, modelLabel).map(g => {
    const value = g.runs.reduce((t, r) => t + r.durationMs, 0) / g.runs.length / 1000;
    return { label: g.label, values: [value], texts: [value.toFixed(1) + " s"], runs: g.runs.length };
  });
  return barChart("Average duration by model", null, [{ name: "Average duration", color: "var(--series-1)" }], groups, Math.max(...groups.map(g => g.values[0]), 1));
}

function passRateByRule(runs) {
  const groups = new Map();
  for (const run of runs) {
    for (const rule of run.rules) {
      const count = groups.get(rule.name) ?? { passed: 0, total: 0 };
      count.total++;
      if (rule.ok) count.passed++;
      groups.set(rule.name, count);
    }
  }
  const rows = [...groups].sort(([a], [b]) => byName(a, b)).map(([label, c]) => {
    const value = 100 * c.passed / c.total;
    return { label, values: [value], texts: [percent(value)], runs: c.total };
  });
  return barChart("Pass rate by rule", "Runs with a valid format. Rules that only measure always pass", [{ name: "Pass rate", color: "var(--series-1)" }], rows, 100);
}

function instancesPerRun(runs) {
  const values = runs.filter(r => r.valid && r.instance).map(r => r.instance.got);
  return histogram("Instances per run", "Instances obtained, in runs with a valid format", values, "Instances");
}

function referenceChart(runs) {
  const errors = runs.filter(r => r.valid && r.reference).map(r => r.reference.got - r.reference.expected);
  if (errors.length) return histogram("Distribution of reference errors", "References obtained minus requested, in runs with a valid format", errors, "Reference error");
  // These runs did not request a number of references, so there is no error to measure
  const values = runs.filter(r => r.valid && r.references !== null).map(r => r.references);
  return histogram("References per run", "No number of references was requested, so these are the references obtained, in runs with a valid format", values, "References");
}

/**
 * What a run used out of what it had, as averages per run for each metamodel: "9.6 of 193".
 * The bar is the share of the total.
 *
 * @param field      the property of the run with the part used
 * @param totalField the property of the run with the total
 */
function usedPerMetamodel(title, subtitle, runs, field, totalField) {
  const measured = runs.filter(r => r.valid && r[field] !== null && r[totalField] !== null);
  if (!measured.length) return emptyChart(title, "No data: no run has this value.");
  const groups = groupsBy(measured, r => r.metamodel).map(g => {
    const used = g.runs.reduce((t, r) => t + r[field], 0), total = g.runs.reduce((t, r) => t + r[totalField], 0);
    const average = (sum) => String(+(sum / g.runs.length).toFixed(1));
    return { label: g.label, values: [total ? 100 * used / total : 0], texts: [average(used) + " of " + average(total)], runs: g.runs.length };
  });
  return barChart(title, subtitle, [{ name: "Average per run", color: "var(--series-1)" }], groups, 100);
}

function classesPerMetamodel(runs) {
  return usedPerMetamodel("Classes per metamodel", "Different classes instantiated out of the metamodel's concrete classes, on average in runs with a valid format",
    runs, "classes", "concreteClasses");
}

function optionalAttributesPerMetamodel(runs) {
  return usedPerMetamodel("Optional attributes per metamodel", "Optional non-boolean attributes with a value out of those the model's instances could fill, on average in runs with a valid format",
    runs, "optionalAttributes", "fillableAttributes");
}

const DISTRIBUTION_BINS = 10;
const distributionBinLabel = (i) => (i / DISTRIBUTION_BINS).toFixed(1) + " to " + ((i + 1) / DISTRIBUTION_BINS).toFixed(1);

/** The runs of each range of class distribution, whose values go from 0 to 1. The last range includes the 1. */
function distributionCounts(values) {
  const counts = new Array(DISTRIBUTION_BINS).fill(0);
  // the small addition keeps a value on a limit in its range, whatever the rounding of the product
  for (const v of values) counts[Math.min(DISTRIBUTION_BINS - 1, Math.floor(v * DISTRIBUTION_BINS + 1e-9))]++;
  return counts;
}

/**
 * A row per group and a column per range of values, with the runs of each cell: how the runs of each group spread over the ranges.
 *
 * @param group    the name of the groups, for the table
 * @param groups   [{ label, runs, counts: [runs per column] }]
 * @param heads    the text of each column above the cells
 * @param binLabel the text of a column in the tooltip and the table
 */
function heatChart(title, subtitle, group, groups, heads, binLabel) {
  const largest = Math.max(...groups.flatMap(g => g.counts));
  const grid = el("div", { class: "heat", style: "grid-template-columns:minmax(64px, 20%) repeat(" + heads.length + ", minmax(0, 1fr))" }, el("div", {}));
  for (const head of heads) grid.append(el("div", { class: "heat-head" }, head));
  for (const g of groups) {
    grid.append(el("div", { class: "heat-name" }, g.label));
    g.counts.forEach((count, i) => {
      const strength = Math.round(12 + 88 * count / largest);
      grid.append(el("div", {
        class: "heat-cell" + (strength >= 90 ? " strong" : ""), tabindex: 0,
        style: count ? "background:color-mix(in srgb, var(--series-1) " + strength + "%, transparent)" : "",
        "data-tip": g.label + ": " + binLabel(i) + "\n" + count + (count === 1 ? " run" : " runs"),
      }, count ? String(count) : ""));
    });
  }
  return chartCard(title, subtitle, grid, {
    headers: [group[0].toUpperCase() + group.slice(1), ...heads.map((_, i) => binLabel(i)), "Runs"],
    rows: groups.map(g => [g.label, ...g.counts, g.runs]),
  });
}

function classDistributionBy(group, runs, keyOf) {
  const title = "Class distribution by " + group;
  const measured = runs.filter(r => r.valid && r.classDistribution !== null);
  if (!measured.length) return emptyChart(title, "No data: no run has this value.");
  const groups = groupsBy(measured, keyOf).map(g => ({ label: g.label, runs: g.runs.length, counts: distributionCounts(g.runs.map(r => r.classDistribution)) }));
  const heads = Array.from({ length: DISTRIBUTION_BINS }, (_, i) => (i / DISTRIBUTION_BINS).toFixed(1));
  return heatChart(title, "Runs with a valid format in each range of class distribution, from 0 = all in one class to 1 = perfectly even", group, groups, heads, distributionBinLabel);
}

function depthByMetamodel(runs) {
  const title = "Depth by metamodel";
  const measured = runs.filter(r => r.valid && r.depth !== null);
  if (!measured.length) return emptyChart(title, "No data: no run has this value.");
  // Only the depths of some run: a single deep model must not leave the chart full of empty columns
  const depths = [...new Set(measured.map(r => r.depth))].sort((a, b) => a - b);
  const groups = groupsBy(measured, r => r.metamodel).map(g => {
    const counts = new Array(depths.length).fill(0);
    for (const r of g.runs) counts[depths.indexOf(r.depth)]++;
    return { label: g.label, runs: g.runs.length, counts };
  });
  const heads = depths.map(String);
  const skips = depths[depths.length - 1] - depths[0] + 1 > depths.length;
  return heatChart(title, "Runs with a valid format at each depth: levels in the containment tree, counting the root as level 1" + (skips ? ". Depths without runs are not shown" : ""), "metamodel", groups, heads, i => heads[i]);
}

/**
 * The average of some values per run, in runs with a valid format, side by side per metamodel and
 * per input format. A group without values shows N/A, not a 0.
 *
 * @param series [{ name, color, field }], where field is the property of the run
 * @param format the text of a value
 * @param max    the value of a full bar, or null for the largest average
 */
function qualityChart(title, subtitle, series, runs, format, max) {
  const valid = runs.filter(r => r.valid);
  if (!valid.some(r => series.some(s => r[s.field] !== null))) return emptyChart(title, "No data: no run has this value.");
  const average = (members, field) => {
    const values = members.map(r => r[field]).filter(v => v !== null);
    return values.length ? values.reduce((t, v) => t + v, 0) / values.length : null;
  };
  const groupings = [["Metamodel", r => r.metamodel], ["Input format", r => r.input]].map(([name, keyOf]) => ({
    name,
    groups: groupsBy(valid, keyOf).map(g => {
      const values = series.map(s => average(g.runs, s.field));
      return { label: g.label, values, texts: values.map(v => v === null ? "N/A" : format(v)), runs: g.runs.length };
    }),
  }));
  const scale = max ?? Math.max(1, ...groupings.flatMap(g => g.groups.flatMap(group => group.values.filter(v => v !== null))));
  // One group is a number, not a chart, as in barChart
  const shown = groupings.filter(g => g.groups.length > 1);
  if (!shown.length) return barChart(title, subtitle, series, groupings[0].groups, scale);

  const content = el("div", {});
  if (series.length > 1) content.append(barLegend(series));
  content.append(el("div", { class: "bar-columns" }, ...shown.map(g =>
    el("div", {}, el("div", { class: "bar-column-title" }, "By " + g.name.toLowerCase()), barRows(series, g.groups, scale)))));
  return chartCard(title, subtitle, content, {
    headers: ["Group", ...series.map(s => s.name), "Runs"],
    rows: shown.flatMap(g => g.groups.map(group => [g.name + ": " + group.label, ...group.texts, group.runs])),
  });
}

function qualityCharts(runs) {
  const one = (name, field) => [{ name, color: "var(--series-1)", field }];
  return [
    qualityChart("Class coverage", "Classes used, out of the most a model could use: min(instances, concrete classes)",
      one("Class coverage", "classCoverage"), runs, percent, 100),
    qualityChart("Class distribution", "How evenly instances spread across classes: 0 = all in one class, 1 = perfectly even",
      one("Class distribution", "classDistribution"), runs, v => v.toFixed(2), 1),
    qualityChart("Containment depth", "Average levels in the containment tree, counting the root as level 1",
      one("Containment depth", "depth"), runs, v => v.toFixed(1), null),
    qualityChart("Reference and attribute coverage", "Fillable cross-references with a target, and optional non-boolean attributes with a value", [
      { name: "References", color: "var(--series-1)", field: "referenceCoverage" },
      { name: "Optional attributes", color: "var(--series-2)", field: "attributeCoverage" },
    ], runs, percent, 100),
  ];
}

/**
 * @param kind       "Input", "Output" or "Total", the tokens that the chart compares with the specification rate
 * @param alwaysPlot draws a single group as a chart too, instead of as its figures
 */
function effortChart(kind, group, subtitle, runs, keyOf, alwaysPlot = false) {
  const title = kind + " effort by " + group;
  const field = kind.toLowerCase() + "Tokens";
  const tokensLabel = kind.toLowerCase() + " tokens";
  const groups = groupsBy(runs, keyOf);
  const known = groups.filter(g => g.runs.every(r => r[field] !== null));
  const unknown = groups.filter(g => !known.includes(g)).map(g => g.label);
  const note = [subtitle, unknown.length ? "Left out, with runs without token counts: " + unknown.join(", ") : null].filter(Boolean).join(" · ") || null;
  const points = known.map((g, i) => {
    const tokens = g.runs.reduce((t, r) => t + r[field], 0) / g.runs.length;
    const rate = share(g.runs, r => r.ok);
    return {
      tokens, y: rate, index: i + 1, name: g.label, runs: g.runs.length,
      tip: g.label + " (" + g.runs.length + " runs)\n" + Math.round(tokens).toLocaleString() + " " + tokensLabel + "\n" + percent(rate) + " meet the specification",
    };
  });
  if (!points.length) return emptyChart(title, note ?? "No data.");
  // One group is a number, not a chart, as in barChart
  if (points.length === 1 && !alwaysPlot) {
    const figure = (value, label) => el("div", { class: "figure" }, el("b", {}, value), el("span", {}, label));
    return chartCard(title, [points[0].name, note].filter(Boolean).join(" · "), el("div", { class: "figures" },
      figure(compact(Math.round(points[0].tokens)), "Average " + tokensLabel + " per run"), figure(percent(points[0].y), "Meets specification")));
  }
  const values = points.map(p => Math.max(1, p.tokens));
  // Groups that differ by orders of magnitude pile up on a linear scale; close ones pile up on a logarithmic one
  const logarithmic = Math.max(...values) >= 10 * Math.min(...values);
  let xTicks, xFormat;
  if (logarithmic) {
    points.forEach(p => p.x = Math.log10(Math.max(1, p.tokens)));
    const first = Math.floor(Math.min(...points.map(p => p.x)));
    const last = Math.max(Math.ceil(Math.max(...points.map(p => p.x))), first + 1);
    xTicks = [];
    for (let d = first; d <= last; d++) xTicks.push(d);
    xFormat = (d) => compact(10 ** d);
  } else {
    points.forEach(p => p.x = p.tokens);
    // From zero with a single point: there is no range around it to fit the axis to
    xTicks = ticks(points.length === 1 ? 0 : Math.min(...values), Math.max(...values));
    xFormat = compact;
  }
  const plot = scatter("Average " + tokensLabel + " per run" + (logarithmic ? " (logarithmic scale)" : ""), "Meets specification (%)", points,
    xTicks, [0, 25, 50, 75, 100], xFormat);
  const content = el("div", {}, plot, el("ol", { class: "point-list" }, ...points.map(p => el("li", {}, p.name + " (n=" + p.runs + ")"))));
  return chartCard(title, note, content, {
    headers: [group[0].toUpperCase() + group.slice(1), "Runs", "Avg. " + tokensLabel, "Meets specification"],
    rows: points.map(p => [p.name, p.runs, Math.round(p.tokens).toLocaleString(), percent(p.y)]),
  });
}

/** One row per group, with a dot per run and a line at the group's average: unlike a bar, it shows how much the runs vary. */
function durationChart(group, subtitle, runs, keyOf) {
  const title = "Duration vs " + group;
  if (!runs.length) return emptyChart(title, "No data.");
  const seconds = (r) => r.durationMs / 1000;
  const rowsOf = groupsBy(runs, keyOf).map(g => {
    const values = g.runs.map(seconds).sort((a, b) => a - b);
    const middle = Math.floor(values.length / 2);
    return {
      label: g.label, runs: g.runs, min: values[0], max: values[values.length - 1],
      average: values.reduce((t, v) => t + v, 0) / values.length,
      median: values.length % 2 ? values[middle] : (values[middle - 1] + values[middle]) / 2,
    };
  });
  const xTicks = ticks(0, Math.max(...rowsOf.map(g => g.max)));
  const last = xTicks[xTicks.length - 1];
  const width = 560, rowHeight = 50, top = 8, bottom = 46, left = 8, right = 14;
  const height = top + rowHeight * rowsOf.length + bottom;
  const x = (v) => left + (width - left - right) * v / last;
  const axisY = top + rowHeight * rowsOf.length;
  const plot = svg("svg", { class: "plot", viewBox: `0 0 ${width} ${height}`, role: "img", "aria-label": "Duration of each run by " + group });
  for (const v of xTicks) {
    plot.append(svg("line", { x1: x(v), x2: x(v), y1: top, y2: axisY, stroke: v === 0 ? "var(--axis)" : "var(--border)" }));
    plot.append(svg("text", { class: "tick", x: x(v), y: axisY + 18, "text-anchor": "middle" }, compact(v)));
  }
  plot.append(svg("text", { x: left + (width - left - right) / 2, y: height - 8, "text-anchor": "middle" }, "Duration (s)"));
  rowsOf.forEach((g, i) => {
    const rowTop = top + rowHeight * i, center = rowTop + 32;
    plot.append(svg("text", { x: left + 6, y: rowTop + 14 }, g.label + " · average " + g.average.toFixed(1) + " s"));
    // The same spread on every render: the vertical position only keeps the dots apart
    g.runs.forEach((r, j) => plot.append(svg("circle", { cx: x(seconds(r)), cy: center + (j % 5 - 2) * 3, r: 4, fill: SERIES.format.color, stroke: "var(--panel)", "stroke-width": 2 })));
    plot.append(svg("line", { x1: x(g.average), x2: x(g.average), y1: center - 11, y2: center + 11, stroke: "var(--text)", "stroke-width": 2 }));
    g.runs.forEach((r, j) => plot.append(svg("circle", { class: "hit", cx: x(seconds(r)), cy: center + (j % 5 - 2) * 3, r: 8, "data-tip": r.id + "\n" + seconds(r).toFixed(1) + " s" })));
  });
  return chartCard(title, subtitle + "One dot per run; the line marks the average", plot, {
    headers: [group[0].toUpperCase() + group.slice(1), "Runs", "Average", "Median", "Min", "Max"],
    rows: rowsOf.map(g => [g.label, g.runs.length, ...[g.average, g.median, g.min, g.max].map(v => v.toFixed(1) + " s")]),
  });
}

/** @param runs every run, those without a response included, so that each group shows its share */
function noResponseChart(group, runs, keyOf) {
  const share = (count, g) => count + " (" + percent(100 * count / g.runs.length) + ")";
  const groups = groupsBy(runs, keyOf).map(g => {
    const timeouts = g.runs.filter(r => r.timedOut).length;
    const errors = g.runs.filter(r => r.noResponse && !r.timedOut).length;
    return { label: g.label, values: [timeouts, errors], texts: [share(timeouts, g), share(errors, g)], runs: g.runs.length };
  });
  return barChart("No response per " + group,
    "Runs whose LLM call timed out or failed with an error (e.g., an API usage limit), and their share of the group. They are left out of every other chart",
    [{ name: "Timeouts", color: "var(--series-1)" }, { name: "API errors", color: "var(--series-2)" }],
    groups, Math.max(1, ...groups.flatMap(g => g.values)));
}

const OUTPUT_TOKENS_NOTE = "As reported by the provider; output tokens can include reasoning that is not in the response";

// ==========================
// Instances requested and model
// ==========================

/** The instances requested whose runs the charts show, or null for all of them: All is the default for each batch. */
let chartsInstances = null;
/** The LLM model (modelLabel) whose runs the charts show, or null for all of them: All is the default for each batch. */
let chartsModel = null;

/** The numbers of instances requested in these runs, in increasing order. */
function instanceSizes(runs) {
  return [...new Set(runs.map(r => r.instancesRequested).filter(n => n !== null))].sort((a, b) => a - b);
}

/** The models of these runs, in alphabetical order. */
function modelNames(runs) {
  return [...new Set(runs.map(modelLabel))].sort(byName);
}

const ofInstances = (r) => chartsInstances === null || r.instancesRequested === chartsInstances;
const ofModel = (r) => chartsModel === null || modelLabel(r) === chartsModel;

/**
 * The runs of the instances requested and the model that are selected. Without a choice to make (a single value) or
 * with a selection that the batch does not have, it selects all of them.
 *
 * @param allRuns every run of the batch, which decides the choices; by default, the runs themselves
 */
function selectedRuns(runs, allRuns = runs) {
  const sizes = instanceSizes(allRuns);
  if (sizes.length < 2 || !sizes.includes(chartsInstances)) chartsInstances = null;
  const models = modelNames(allRuns);
  if (models.length < 2 || !models.includes(chartsModel)) chartsModel = null;
  return runs.filter(r => ofInstances(r) && ofModel(r));
}

/**
 * Buttons to choose one of these values, with the runs of each (among those of the other choice): only when the
 * runs have more than one value.
 */
function filterButtons(label, values, current, choose, count, onSelect) {
  if (values.length < 2) return null;
  const button = (value, text, runs) => el("button", {
    type: "button", "aria-pressed": String(current === value),
    onclick: () => { choose(value); onSelect(); }
  }, text, el("span", { class: "instances-count" }, runs.toLocaleString() + " runs"));
  return el("div", { class: "instances-filter", role: "group", "aria-label": label },
    el("span", {}, label),
    button(null, "All", count(null)),
    ...values.map(v => button(v, String(v), count(v))));
}

function instancesSelector(allRuns, onSelect) {
  const ofTheModel = allRuns.filter(ofModel);
  return filterButtons("Instances requested", instanceSizes(allRuns), chartsInstances, v => { chartsInstances = v; },
    v => ofTheModel.filter(r => v === null || r.instancesRequested === v).length, onSelect);
}

function modelSelector(allRuns, onSelect) {
  const ofTheInstances = allRuns.filter(ofInstances);
  return filterButtons("LLM model", modelNames(allRuns), chartsModel, v => { chartsModel = v; },
    v => ofTheInstances.filter(r => v === null || modelLabel(r) === v).length, onSelect);
}

/**
 * @param allRuns  every run, those without a response from the LLM included
 * @param runs     the runs with a response
 * @param onSelect called after choosing other instances requested or another model; by default the charts are drawn again
 */
function renderCharts(allRuns, runs, onSelect = () => renderCharts(allRuns, runs)) {
  // The selection first, as it may fall back to all: the buttons then show it
  const shownAllRuns = selectedRuns(allRuns);
  runs = selectedRuns(runs, allRuns);
  const selectors = [instancesSelector(allRuns, onSelect), modelSelector(allRuns, onSelect)].filter(Boolean);
  allRuns = shownAllRuns;
  const sections = [
    ["Results by group", [
      ratesChart("Metamodel", runs, r => r.metamodel),
      ratesChart("LLM provider", runs, r => r.provider),
      ratesChart("LLM model", runs, r => r.provider + " / " + r.model),
      ratesChart("Input format", runs, r => r.input),
      ratesChart("Output format", runs, r => r.output),
      ratesChart("Input / output", runs, r => r.input + " / " + r.output),
    ]],
    ["Models", [successByModel(runs), durationByModel(runs)]],
    ["Validation", [passRateByRule(runs), instancesPerRun(runs), referenceChart(runs), classesPerMetamodel(runs), optionalAttributesPerMetamodel(runs),
      classDistributionBy("metamodel", runs, r => r.metamodel), classDistributionBy("input format", runs, r => r.input), depthByMetamodel(runs)]],
    ["Quality", qualityCharts(runs)],
    ["Effort and duration", [
      effortChart("Input", "format", "By input format", runs, r => r.input),
      effortChart("Input", "metamodel", null, runs, r => r.metamodel),
      effortChart("Input", "model", null, runs, modelLabel, true),
      effortChart("Output", "format", "By output format. " + OUTPUT_TOKENS_NOTE, runs, r => r.output),
      effortChart("Output", "metamodel", OUTPUT_TOKENS_NOTE, runs, r => r.metamodel),
      effortChart("Output", "model", OUTPUT_TOKENS_NOTE, runs, modelLabel, true),
      effortChart("Total", "format", "By input format. " + OUTPUT_TOKENS_NOTE, runs, r => r.input),
      effortChart("Total", "metamodel", OUTPUT_TOKENS_NOTE, runs, r => r.metamodel),
      effortChart("Total", "model", OUTPUT_TOKENS_NOTE, runs, modelLabel, true),
      durationChart("model", "", runs, modelLabel),
      durationChart("format", "By input format. ", runs, r => r.input),
      durationChart("metamodel", "", runs, r => r.metamodel),
    ]],
    ["No response from the LLM", [
      noResponseChart("LLM", allRuns, modelLabel),
      noResponseChart("metamodel", allRuns, r => r.metamodel),
      noResponseChart("input format", allRuns, r => r.input),
    ]],
  ];
  $("charts").replaceChildren(...selectors, ...sections.flatMap(([title, charts]) =>
    [el("h3", { class: "chart-group" }, title), el("div", { class: "charts" }, ...charts)]));
}

// ==========================
// Tooltip of the marks
// ==========================

function showTip(target, x, y) {
  const tip = $("tip");
  tip.textContent = target.getAttribute("data-tip");
  tip.hidden = false;
  const box = tip.getBoundingClientRect();
  tip.style.left = Math.max(4, Math.min(x + 12, innerWidth - box.width - 4)) + "px";
  tip.style.top = Math.max(4, y - box.height - 10) + "px";
}

function initTooltip() {
  const charts = $("charts");
  charts.addEventListener("pointermove", (e) => {
    const target = e.target.closest?.("[data-tip]");
    if (target) showTip(target, e.clientX, e.clientY); else $("tip").hidden = true;
  });
  charts.addEventListener("pointerleave", () => { $("tip").hidden = true; });
  charts.addEventListener("focusin", (e) => {
    const target = e.target.closest?.("[data-tip]");
    if (!target) return;
    const box = target.getBoundingClientRect();
    showTip(target, box.left + box.width / 2, box.top + box.height / 2);
  });
  charts.addEventListener("focusout", () => { $("tip").hidden = true; });
}
