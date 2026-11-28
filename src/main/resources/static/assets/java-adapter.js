const executionMode = "Java 展示模式";
async function request(path, body) {
  const response = await fetch("/api/mock/" + path, {
    method: body ? "POST" : "GET",
    headers: { "Content-Type": "application/json" },
    cache: "no-store",
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  if (!response.ok)
    throw new Error("無法完成操作，請檢查輸入或稍後再試");
  return response.json();
}
