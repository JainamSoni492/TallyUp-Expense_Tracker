#!/usr/bin/env python3
"""
Builds app/src/main/assets/icons/mdi.tsv, the offline icon library used by TallyUp's icon picker.

Source : Pictogrammers "Material Design Icons" (MDI) SVGs, 24x24, one <path> each (Apache 2.0, see LICENSE-MDI.txt).
Usage  : python3 tools/icons/build_icon_asset.py <dir-with-mdi-svgs> [--out app/src/main/assets/icons]

Line format (tab separated):  name <TAB> groupCode <TAB> extra keywords <TAB> svg path data
The app reads this file as-is; all curation (brand exclusion, groups, synonyms, "popular") happens here so it can
be checked offline. Re-run the script to refresh the set; icon keys are the MDI names and never change meaning.
"""
import os, re, sys, shutil

GROUPS = ["money", "shop", "food", "transport", "travel", "home", "health", "edu", "fun", "people", "places", "nature", "tech", "other"]

# Brand / trademark logos are not bundled.
BRAND_PREFIXES = (
    "android", "angular", "apple", "bitbucket", "centos", "debian", "docker", "dropbox", "facebook", "fedora", "firefox",
    "github", "gitlab", "gog", "google", "hulu", "instagram", "jira", "kickstarter", "language-", "linkedin", "linux",
    "microsoft", "netflix", "nintendo", "nodejs", "npm", "opera", "origin", "patreon", "pinterest", "quora", "raspberry",
    "react", "reddit", "redhat", "sina", "skype", "slack", "snapchat", "soundcloud", "spotify", "steam", "trello", "twitch",
    "twitter", "ubuntu", "vimeo", "vuejs", "wechat", "whatsapp", "wordpress", "yahoo", "youtube", "sony", "playstation",
    "xbox", "windows", "paypal", "stripe", "amazon", "ebay", "etsy", "uber", "lyft", "airbnb", "tesla", "bmw", "ford",
    "ev-plug-tesla", "kubernetes", "alipay", "venmo", "visa", "mastercard", "shopify", "telegram", "discord", "tiktok", "sketch", "figma", "adobe",
)

# Priority order: the first group that owns one of the name's tokens wins.
GROUP_TOKENS = {
    "money": "cash currency coin coins bank wallet credit piggy safe receipt invoice finance bitcoin percent calculator "
             "chart trending sack atm pos contactless balance cash-register bill loan",
    "food": "food silverware coffee tea beer wine glass-wine glass-mug pizza hamburger cake cookie bread fruit carrot fish "
            "cup bottle noodles rice egg baguette pasta cheese candy popcorn bowl grill kitchen fridge cupcake donut "
            "food-apple muffin pretzel taco hot-dog ice-cream lollipop mushroom pepper corn cheese baby-bottle",
    "transport": "car bus train tram subway taxi bike bicycle motorbike motorcycle scooter truck gas ev ferry boat ship "
                 "road traffic parking tire engine oil rv van moped steering",
    "travel": "airplane airport hotel beach luggage passport compass tent camping suitcase palm ski hiking island "
              "earth globe",
    "shop": "cart shopping store storefront basket gift tag tags sale bag hanger tshirt hat-fedora shoe sunglasses price "
            "barcode purse diamond ring package",
    "home": "home house lightbulb flash lamp sofa couch bed door window curtains fan air-conditioner washing dishwasher "
            "stove toilet shower bathtub faucet wifi router television tv fire pipe hammer wrench tools screwdriver "
            "broom vacuum garage water-pump pot-steam",
    "health": "heart hospital medical pill needle stethoscope doctor ambulance tooth dumbbell yoga meditation bandage virus "
              "thermometer pulse dna run walk medication hospital-box",
    "edu": "school book books library graduation pencil pen notebook backpack certificate briefcase office ruler "
           "teach presentation",
    "fun": "movie music gamepad controller ticket theater drama party balloon dice puzzle guitar piano microphone "
           "headphones camera palette brush soccer basketball tennis golf bowling karaoke radio football baseball "
           "cards-playing slot-machine",
    "people": "account human baby face family emoticon people",
    "places": "map marker city domain castle church mosque factory warehouse mailbox town-hall bridge",
    "nature": "paw tree flower leaf weather sun moon cloud snowflake water bug bird cat dog rabbit turtle pine sprout "
              "cactus waves panda owl",
    "tech": "laptop cellphone phone monitor desktop tablet keyboard mouse printer bluetooth database server code usb battery "
            "chip memory robot lan cloud",
}

# Extra search words (not in the icon name).
SYNONYMS = {
    "cash": "money notes rupee", "currency-inr": "rupee rupees inr india", "currency-usd": "dollar dollars usd",
    "currency-eur": "euro eur", "currency-gbp": "pound gbp sterling", "piggy": "savings save pig",
    "bank": "banking deposit", "wallet": "purse money", "credit": "card debit payment", "receipt": "bill invoice",
    "invoice": "bill", "silverware": "restaurant dining eat meal food", "cart": "grocery shopping trolley",
    "gas": "fuel petrol diesel", "hospital": "health medical clinic", "pill": "medicine medical pharmacy",
    "airplane": "flight travel plane", "briefcase": "work job salary business", "school": "education tuition college",
    "lightbulb": "electricity power utility", "flash": "electricity power", "water": "utility bill",
    "wifi": "internet broadband", "cellphone": "mobile recharge phone", "television": "tv cable dth",
    "home": "house rent mortgage", "movie": "cinema film", "gamepad": "gaming games", "paw": "pet pets animal",
    "baby": "child kids", "dumbbell": "gym fitness workout", "tag": "label price discount", "gift": "present donation",
    "hand-coin": "loan lend borrow tip salary", "chart-line": "investment stocks growth", "trending-up": "investment growth profit",
    "percent": "interest discount tax", "scale-balance": "tax legal law", "sack": "savings money", "safe": "vault savings",
    "calendar": "date monthly", "tools": "repair maintenance", "wrench": "repair service", "car": "vehicle auto",
    "taxi": "cab ride", "train": "metro rail", "bus": "commute", "bike": "bicycle cycle", "bed": "hotel stay sleep",
    "umbrella": "insurance rain", "shield": "insurance security", "heart": "charity donation health",
    "coffee": "cafe", "beer": "bar drinks alcohol", "wine": "bar drinks alcohol", "cake": "bakery dessert birthday",
    "pizza": "fastfood", "hamburger": "fastfood burger", "account": "person user profile", "human": "person people",
    "domain": "building office company", "map-marker": "place location pin", "store": "shop market",
    "storefront": "shop market", "bitcoin": "crypto", "ethereum": "crypto", "briefcase-outline": "work job",
    "file-document": "paper bill document", "text-box": "note", "tag-multiple": "labels tags",
}

# Curated first page of the picker ("Popular"): finance-flavoured icons, all must exist in the set.
POPULAR = """
cash cash-multiple cash-plus cash-minus cash-100 cash-refund cash-fast cash-register hand-coin hand-coin-outline
bank bank-outline bank-transfer bank-transfer-in bank-transfer-out wallet wallet-outline wallet-plus wallet-giftcard piggy-bank
piggy-bank-outline safe safe-square credit-card credit-card-outline credit-card-plus credit-card-multiple credit-card-clock
currency-inr currency-usd currency-eur currency-gbp currency-btc receipt receipt-text file-document-outline invoice-text
percent percent-outline calculator chart-line chart-areaspline chart-pie chart-bar trending-up trending-down finance
home home-outline home-city office-building domain lightbulb lightbulb-outline flash water wifi cellphone television
gas-station car car-wrench bus train taxi bicycle motorbike airplane bed beach bag-suitcase map-marker
silverware-fork-knife food food-fork-drink coffee coffee-outline beer glass-wine pizza hamburger cake-variant cart cart-outline
shopping shopping-outline store storefront basket tag tag-outline sale gift gift-outline tshirt-crew shoe-sneaker
hospital-box medical-bag pill heart heart-pulse tooth dumbbell run school school-outline book-open-variant
briefcase briefcase-outline laptop movie music gamepad-variant ticket-confirmation party-popper palette
account account-outline account-group baby-face-outline human-male-female paw dog cat flower tree
target flag-checkered star-outline shield-check umbrella calendar-month calendar-check bell-outline
tools wrench hammer-wrench washing-machine fire sofa wardrobe dots-horizontal bookmark-outline label-outline
""".split()


def svg_path(text):
    m = re.search(r'<path d="([^"]+)"', text)
    return m.group(1) if m else None


def classify(name):
    toks = name.split("-")
    joined = set(toks) | {"-".join(toks[i:i + 2]) for i in range(len(toks) - 1)}
    for g in GROUPS[:-1]:
        owned = set(GROUP_TOKENS[g].split())
        if owned & joined:
            return g
    return "other"


def keywords(name):
    words = []
    toks = name.split("-")
    for key, extra in SYNONYMS.items():
        kt = key.split("-")
        if all(t in toks for t in kt):
            words.extend(extra.split())
    seen, out = set(), []
    for w in words:
        if w not in seen and w not in toks:
            seen.add(w); out.append(w)
    return " ".join(out)


def main():
    src = sys.argv[1]
    out = "app/src/main/assets/icons"
    if "--out" in sys.argv:
        out = sys.argv[sys.argv.index("--out") + 1]
    os.makedirs(out, exist_ok=True)
    names = sorted(f[:-4] for f in os.listdir(src) if f.endswith(".svg"))
    kept, skipped_brand, skipped_bad = [], [], []
    for n in names:
        if n.startswith(BRAND_PREFIXES):
            skipped_brand.append(n); continue
        d = svg_path(open(os.path.join(src, n + ".svg"), encoding="utf-8").read())
        if not d or "\t" in d or "\n" in d:
            skipped_bad.append(n); continue
        kept.append((n, classify(n), keywords(n), d))
    missing = [p for p in POPULAR if p not in {k[0] for k in kept}]
    if missing:
        sys.exit("POPULAR keys missing from the set: %s" % missing)
    with open(os.path.join(out, "mdi.tsv"), "w", encoding="utf-8", newline="\n") as f:
        for n, g, kw, d in kept:
            f.write("%s\t%s\t%s\t%s\n" % (n, g, kw, d))
    shutil.copy(os.path.join(src, "LICENSE"), os.path.join(out, "LICENSE-MDI.txt"))
    # Popular list is shipped as data too, so the app has no second list to keep in sync.
    with open(os.path.join(out, "popular.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(dict.fromkeys(POPULAR)) + "\n")
    by = {}
    for _, g, _, _ in kept:
        by[g] = by.get(g, 0) + 1
    print("icons kept:", len(kept), "| brand-skipped:", len(skipped_brand), "| unreadable:", len(skipped_bad))
    print("groups:", by)
    print("popular:", len(dict.fromkeys(POPULAR)))


if __name__ == "__main__":
    main()
