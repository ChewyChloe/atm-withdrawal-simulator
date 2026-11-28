const fs = require("node:fs");
const root = "src/main/resources/static";
const read = path => fs.readFileSync(root + "/" + path, "utf8");
const adapter = fs.readFileSync("scripts/offline-adapter.js", "utf8");
const images = new Map();
function inlineImages(input) {
  return input.replace(/\/assets\/[\w/-]+\.(svg|webp)/g, (url, extension) => {
    if (!images.has(url)) {
      const mime = extension === "svg" ? "image/svg+xml" : "image/webp";
      images.set(url, "data:" + mime + ";base64," + fs.readFileSync(root + url).toString("base64"));
    }
    return images.get(url);
  });
}
const html = read("index.html")
  .replace(/<link rel="stylesheet" href="\/([^"]+)" \/>/g, (_, path) => "<style>" + read(path) + "</style>")
  .replace(/<script src="\/([^"]+)" defer><\/script>/g, (_, path) =>
    "<script defer>\n" + (path.endsWith("java-adapter.js") ? adapter : read(path)) + "\n</script>");
const scripts = html.match(/<script defer>[\s\S]*?<\/script>/g);
fs.writeFileSync(process.argv[2] || "atm-preview.html",
  inlineImages(html.replace(/<script defer>[\s\S]*?<\/script>/g, "").replace("</body>", scripts.join("\n") + "</body>")));
