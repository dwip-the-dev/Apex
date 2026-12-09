#!/usr/bin/env python3
"""Compile EasyList + EasyPrivacy into the compact JS rule tables used by
Apex Shield (app/src/main/assets/extensions/apex_shield/rules.js).

This mirrors the parts of Brave's adblock engine that run inside a
WebExtension: full ABP network syntax (anchors, separators, wildcards,
resource-type / third-party / domain options, @@ exceptions, important,
redirect resources) plus generic and domain cosmetic filtering. Procedural
cosmetics (#?#), scriptlets and CSP/rewrite/removeparam options are skipped
on purpose: they cannot be expressed safely through webRequest alone.

Usage:
    generate_shield_rules.py <easylist.txt> <easyprivacy.txt> [output.js]
With no arguments it downloads both lists to the current directory.
"""
import json
import re
import sys
import urllib.request
from collections import defaultdict
from pathlib import Path

KNOWN_OPTIONS = {
    "script", "image", "stylesheet", "media", "font", "object",
    "xmlhttprequest", "websocket", "other", "subdocument", "ping", "beacon",
    "document", "main_frame", "third-party", "important", "domain",
    "redirect", "redirect-rule", "genericblock", "inline-script", "empty",
    "rewrite", "removeparam", "csp", "webrtc", "generichide", "popup",
    "specifichide", "all", "3p", "1p", "xhr", "ghide", "shide",
    "badfilter", "denyallow", "strict3p", "strict1p",
    # EasyList aliases / newer options (audit fix: without these the whole
    # $-suffix stayed in the pattern and the rule could never match):
    # "doc" is the document-type alias, "to" restricts target domains
    # like "domain", "elemhide" is a cosmetic rule, "match-case" is a
    # case flag we approximate as case-insensitive.
    "doc", "to", "elemhide", "match-case",
    # uBO options/aliases seen in the wild:
    "frame", "css", "from", "urlskip", "ipaddress", "reason",
    "method", "replace", "cname", "uritransform", "popunder",
}
SKIP_OPTIONS = {"rewrite", "removeparam", "csp", "urlskip", "replace", "uritransform"}
# Resource types the runtime can match; any other option name reaching
# parse_options' fallback is ignored instead of becoming a dead type.
KNOWN_TYPES = {
    "script", "image", "stylesheet", "media", "font", "object",
    "xmlhttprequest", "websocket", "other", "subdocument", "ping",
    "beacon", "document", "xslt",
}
REDIRECT_ALIASES = {
    "noopjs": "noop.js",
    "noop.txt": "noop.txt",
    "nooptext": "noop.txt",
    "noopjson": "noop.txt",
    "noopmp3": "noop.txt",
    "noopmp3-0.1s": "noop.txt",
    "blank-mp4": "blank.mp4",
    "1x1.gif": "1x1.gif",
    "2x2.png": "1x1.gif",
    "32x32.png": "1x1.gif",
}
# ABP option tokens may start with a digit ("1p", "3p").
OPTION_RE = re.compile(r"^~?[a-z0-9][a-z0-9-]*(=.*)?$")
TOKEN_RE = re.compile(r"[a-z0-9]+")


def split_options(pattern):
    """Split ABP pattern/options at the last '$' that starts valid options."""
    for idx in range(len(pattern) - 1, -1, -1):
        if pattern[idx] != "$":
            continue
        suffix = pattern[idx + 1:]
        if not suffix:
            continue
        tokens = [t.strip() for t in suffix.split(",") if t.strip()]
        # Accept any option-shaped token: one unknown token (header=,
        # permissions=, ...) must not keep the whole $suffix glued to the
        # pattern, which used to make those rules permanently dead.
        # parse_options ignores names/types it does not understand.
        if tokens and all(OPTION_RE.match(t) for t in tokens):
            return pattern[:idx], tokens
    return pattern, []


def parse_options(tokens):
    types_pos, types_neg = [], []
    third_party = -1
    include, exclude = [], []
    important = 0
    redirect = ""
    skip = False
    generic_hide = False
    popup = False
    generic_block = False
    specific_hide = False
    for token in tokens:
        negated = token.startswith("~")
        body = token[1:] if negated else token
        name, _, value = body.partition("=")
        if name == "doc":
            name = "document"
        elif name == "main_frame":
            name = "document"
        elif name == "frame":
            name = "subdocument"
        elif name == "css":
            name = "stylesheet"
        if name in SKIP_OPTIONS:
            skip = True
        elif name == "third-party":
            third_party = 0 if negated else 1
        elif name == "3p":
            third_party = 0 if negated else 1
        elif name == "1p":
            third_party = 1 if negated else 0
        elif name == "strict3p":
            third_party = 1
        elif name == "strict1p":
            third_party = 0
        elif name == "xhr":
            (types_neg if negated else types_pos).append("xmlhttprequest")
        elif name == "all":
            pass
        elif name in ("specifichide", "shide"):
            specific_hide = True
        elif name in ("domain", "denyallow", "to", "from"):
            for part in value.split("|"):
                part = part.strip().lower().rstrip(".")
                if not part:
                    continue
                if part.startswith("~"):
                    exclude.append(part[1:])
                else:
                    include.append(part)
        elif name == "important":
            important = 1
        elif name in ("redirect", "redirect-rule"):
            redirect = REDIRECT_ALIASES.get(value.strip(), value.strip())
        elif name in ("generichide", "ghide", "elemhide"):
            generic_hide = True
        elif name == "match-case":
            # Unsupported precisely (matching is case-insensitive); parsed
            # so the rule still applies instead of staying a dead pattern.
            pass
        elif name in ("method", "ipaddress", "reason", "cname", "popunder"):
            # uBO restrictions we cannot express via webRequest; parsed
            # and ignored so the underlying rule still applies.
            pass
        elif name == "badfilter":
            skip = True
        elif name == "popup":
            popup = True
        elif name == "genericblock":
            generic_block = True
        elif name == "empty":
            skip = True
        elif name in KNOWN_TYPES:
            (types_neg if negated else types_pos).append(name)
        elif name == "js":
            (types_neg if negated else types_pos).append("script")
        # Unknown option names are ignored (like method= above): appending
        # them as resource types would make the rule silently dead.
    type_text = ",".join(types_pos + ["~" + t for t in types_neg])
    return (
        type_text, third_party, include, exclude, important, redirect, skip,
        generic_hide, popup, generic_block, specific_hide,
    )


def parse_domain_list(text):
    positive, negative = [], []
    for part in text.split(","):
        part = part.strip().lower().rstrip(".")
        if not part:
            continue
        if part.startswith("~"):
            negative.append(part[1:])
        else:
            positive.append(part)
    return positive, negative


class Collector:
    def __init__(self):
        self.hosts = set()
        self.exception_hosts = set()
        self.host_rules = defaultdict(set)
        self.token_rules = defaultdict(set)
        self.cosmetic_generic = set()
        self.cosmetic_domain = defaultdict(set)
        self.cosmetic_generic_exceptions = set()
        self.cosmetic_domain_exceptions = defaultdict(set)
        self.cosmetic_generic_excluded = defaultdict(set)
        self.css_generic = set()
        self.css_domain = defaultdict(set)
        self.css_generic_excluded = defaultdict(set)
        self.generichide_hosts = set()
        self.specifichide_hosts = set()
        self.counts = defaultdict(int)

    # -- cosmetic ---------------------------------------------------------
    def _valid_selector(self, selector):
        return (
            0 < len(selector) <= 500
            and not selector.startswith("+")
            and "{" not in selector
            and "}" not in selector
            and "\n" not in selector
        )

    def add_hide(self, positive, negative, selector, exception=False):
        selector = selector.strip()
        if not self._valid_selector(selector):
            return
        if exception:
            if not positive and not negative:
                self.cosmetic_generic_exceptions.add(selector)
            for domain in positive:
                self.cosmetic_domain_exceptions[domain].add(selector)
            return
        if not positive:
            self.cosmetic_generic.add(selector)
        for domain in positive:
            self.cosmetic_domain[domain].add(selector)
        for domain in negative:
            self.cosmetic_generic_excluded[domain].add(selector)

    def add_css(self, positive, negative, css):
        css = css.strip()
        if not css or css.startswith("scriptlet") or "{" not in css or "}" not in css:
            return
        if len(css) > 1000:
            return
        if not positive:
            self.css_generic.add(css)
        for domain in positive:
            self.css_domain[domain].add(css)
        for domain in negative:
            self.css_generic_excluded[domain].add(css)

    def add_cosmetic(self, line):
        if "#$#" in line:
            left, css = line.split("#$#", 1)
            self.add_css(*parse_domain_list(left), css)
            self.counts["css"] += 1
            return
        if "#?#" in line:
            self.counts["procedural-skipped"] += 1
            return
        if "#@#" in line:
            left, rest = line.split("#@#", 1)
            if "##" in rest:
                domain_part, selector = rest.split("##", 1)
                pos_a, neg_a = parse_domain_list(left)
                pos_b, neg_b = parse_domain_list(domain_part)
                self.add_hide(pos_a + pos_b, neg_a + neg_b, selector, exception=True)
            else:
                positive, negative = parse_domain_list(left)
                self.add_hide(positive, negative, rest, exception=True)
            self.counts["cosmetic-exception"] += 1
            return
        if "##" in line:
            left, selector = line.split("##", 1)
            positive, negative = parse_domain_list(left)
            self.add_hide(positive, negative, selector, exception=False)
            self.counts["cosmetic"] += 1

    # -- network ----------------------------------------------------------
    def add_network(self, line):
        exception = line.startswith("@@")
        pattern = line[2:] if exception else line
        pattern, tokens = split_options(pattern)
        (
            type_text, third_party, include, exclude, important, redirect, skip,
            generic_hide, popup, generic_block, specific_hide,
        ) = parse_options(tokens)
        if generic_hide or generic_block or specific_hide:
            # $generichide / $genericblock exceptions disable generic
            # cosmetic hiding on a site; $specifichide exceptions disable
            # only the site-specific cosmetic rules. None are network rules.
            if exception:
                host = extract_pattern_host(pattern)
                if host:
                    if specific_hide and not generic_hide and not generic_block:
                        self.specifichide_hosts.add(host)
                        self.counts["specifichide"] += 1
                    else:
                        self.generichide_hosts.add(host)
                        self.counts["generichide"] += 1
            return
        if popup:
            # $popup only applies to popup navigations, which we never block.
            self.counts["popup-skipped"] += 1
            return
        if skip or not pattern:
            self.counts["network-skipped"] += 1
            return
        # Inline-script-only rules cannot be enforced via webRequest.
        positives = [t for t in type_text.split(",") if t and not t.startswith("~")]
        if positives and set(positives) == {"inline-script"}:
            self.counts["network-skipped"] += 1
            return

        rule = [
            1 if exception else 0,
            pattern,
            type_text,
            third_party,
            "|".join(include),
            "|".join(exclude),
            important,
            redirect,
        ]

        if pattern.startswith("||"):
            rest = pattern[2:]
            match = re.match(r"[^/*^]+", rest)
            host = normalize_rule_host(match.group(0)) if match else ""
            if host and "*" not in host and len(host) >= 3:
                remainder = rest[len(match.group(0)):]
                simple = (
                    remainder in ("", "^")
                    and not type_text
                    and third_party < 0
                    and not include
                    and not exclude
                    and not important
                    and not redirect
                )
                if simple:
                    (self.exception_hosts if exception else self.hosts).add(host)
                    self.counts["host-simple"] += 1
                    return
                host_rule = rule.copy()
                host_rule[1] = remainder or "^"
                self.host_rules[host].add(tuple(host_rule))
                self.counts["host-rule"] += 1
                return

        runs = [r for r in TOKEN_RE.findall(pattern.lower()) if len(r) >= 3]
        token = max(runs, key=len) if runs else ""
        self.token_rules[token].add(tuple(rule))
        self.counts["token-rule"] += 1

    def add_line(self, line):
        line = line.strip()
        if not line or line[0] in "![":
            return
        if "##" in line or "#$#" in line or "#?#" in line or "#@#" in line:
            self.add_cosmetic(line)
        else:
            self.add_network(line)


def extract_pattern_host(pattern):
    text = pattern
    if text.startswith("||"):
        text = text[2:]
        match = re.match(r"[^/*^$]+", text)
        return normalize_rule_host(match.group(0)) if match else None
    if text.startswith("|"):
        text = text[1:]
    match = re.match(r"[a-z][a-z0-9+.-]*://([^/]+)", text, re.IGNORECASE)
    if match and "*" not in match.group(1):
        return normalize_rule_host(match.group(1))
    return None


def normalize_rule_host(host):
    """Lowercase + strip trailing dot, port, and IPv6 brackets.

    URL hostnames never carry a port (or brackets), so keys like
    ``etwun.com:8080`` or ``[::1]`` could never be looked up at runtime.
    """
    host = (host or "").strip().lower().rstrip(".")
    if host.startswith("[") and host.endswith("]"):
        host = host[1:-1]
    elif host.count(":") == 1:
        host = host.split(":", 1)[0]
    return host.rstrip(".")


def as_sorted_map(mapping):
    return {key: sorted(values) for key, values in sorted(mapping.items())}


def main(argv):
    args = argv[1:]
    if args:
        # Every argument is a filter-list file, except a trailing .js
        # argument, which is the output path.
        if args[-1].endswith(".js"):
            output = Path(args[-1])
            list_paths = [Path(arg) for arg in args[:-1]]
        else:
            output = Path("app/src/main/assets/extensions/apex_shield/rules.js")
            list_paths = [Path(arg) for arg in args]
    else:
        list_paths = []
        for name, url in [
            ("easylist.txt", "https://easylist.to/easylist/easylist.txt"),
            ("easyprivacy.txt", "https://easylist.to/easylist/easyprivacy.txt"),
        ]:
            path = Path(name)
            if not path.exists():
                print(f"Downloading {url} -> {path}")
                urllib.request.urlretrieve(url, path)
            list_paths.append(path)
        output = Path(
            "app/src/main/assets/extensions/apex_shield/rules.js"
        )

    collector = Collector()
    for path in list_paths:
        text = path.read_text(encoding="utf-8", errors="ignore")
        for line in text.splitlines():
            collector.add_line(line)

    tables = {
        "APEX_HOSTS": sorted(collector.hosts),
        "APEX_EXCEPTION_HOSTS": sorted(collector.exception_hosts),
        "APEX_HOST_RULES": {
            host: [list(rule) for rule in sorted(rules)]
            for host, rules in sorted(collector.host_rules.items())
        },
        "APEX_TOKEN_RULES": {
            token: [list(rule) for rule in sorted(rules)]
            for token, rules in sorted(collector.token_rules.items())
        },
        "APEX_COSMETIC_GENERIC": sorted(collector.cosmetic_generic),
        "APEX_COSMETIC_DOMAIN": as_sorted_map(collector.cosmetic_domain),
        "APEX_COSMETIC_GENERIC_EXCEPTIONS": sorted(
            collector.cosmetic_generic_exceptions
        ),
        "APEX_COSMETIC_DOMAIN_EXCEPTIONS": as_sorted_map(
            collector.cosmetic_domain_exceptions
        ),
        "APEX_COSMETIC_GENERIC_EXCLUDED": as_sorted_map(
            collector.cosmetic_generic_excluded
        ),
        "APEX_CSS_GENERIC": sorted(collector.css_generic),
        "APEX_CSS_DOMAIN": as_sorted_map(collector.css_domain),
        "APEX_CSS_GENERIC_EXCLUDED": as_sorted_map(collector.css_generic_excluded),
        "APEX_GENERICHIDE_HOSTS": sorted(collector.generichide_hosts),
        "APEX_SPECIFICHIDE_HOSTS": sorted(collector.specifichide_hosts),
    }

    header = (
        "/* Generated by tools/generate_shield_rules.py. Do not edit by hand.\n"
        " * Sources: " + ", ".join(path.name for path in list_paths) + ". Counts: "
        + ", ".join(f"{k}={v}" for k, v in sorted(collector.counts.items()))
        + " */\n"
    )
    body = "\n".join(
        f"const {name} = {json.dumps(value, ensure_ascii=True, separators=(',', ':'))};"
        for name, value in tables.items()
    )
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(header + body + "\n", encoding="utf-8")
    print(f"Wrote {output} ({output.stat().st_size} bytes)")
    print(dict(sorted(collector.counts.items())))


if __name__ == "__main__":
    main(sys.argv)
