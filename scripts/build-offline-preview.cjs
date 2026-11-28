const fs = require("node:fs");
const root = "src/main/resources/static";
const read = path => fs.readFileSync(root + "/" + path, "utf8");
const adapter = fs.readFileSync("scripts/offline-adapter.js", "utf8");
const card = "data:image/svg+xml;base64," + Buffer.from(read("assets/card.svg")).toString("base64");
const html = read("index.html")
  .replace(/<link rel="stylesheet" href="\/([^"]+)" \/>/g, (_, path) => "<style>" + read(path) + "</style>")
  .replace(/<script src="\/([^"]+)" defer><\/script>/g, (_, path) =>
    "<script defer>\n" + (path.endsWith("java-adapter.js") ? adapter : read(path)).replaceAll("/assets/card.svg", card) + "\n</script>")
// Inline classic scripts do not defer, so execute them after the machine markup.
const scripts = html.match(/<script defer>[\s\S]*?<\/script>/g);
fs.writeFileSync(process.argv[2] || "atm-preview.html",
  html.replace(/<script defer>[\s\S]*?<\/script>/g, "").replace("</body>", scripts.join("\n") + "</body>"));
