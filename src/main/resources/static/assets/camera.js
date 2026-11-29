const cameraWorld = document.querySelector(".camera-world");
const cameraViewport = document.querySelector(".camera-viewport");
const cameraMachine = cameraWorld.querySelector(".machine");
const cameraScreen = cameraMachine.querySelector(".bezel");
const cameraCash = cameraMachine.querySelector(".cash-mask");
const cameraWallet = cameraMachine.querySelector(".wallet");
let cameraFocused = false;

function frameCamera() {
  if (!cameraFocused) {
    cameraWorld.style.transform = "";
    return;
  }

  const width = cameraViewport.clientWidth;
  const height = cameraViewport.clientHeight;
  // Layout coordinates stay unscaled even while the camera transition is running.
  const left = cameraMachine.offsetLeft + cameraScreen.offsetLeft;
  const right = cameraMachine.offsetLeft + cameraWallet.offsetLeft + cameraWallet.offsetWidth;
  const top = cameraMachine.offsetTop + cameraScreen.offsetTop;
  const bottom = cameraMachine.offsetTop + cameraCash.offsetTop + cameraCash.offsetHeight;
  const margin = Math.min(24, height * .02);
  const scale = Math.max(1, Math.min(1.7,
    (width - 2 * margin) / (right - left),
    (height - 2 * margin) / (bottom - top),
  ));
  const x = (width - (left + right) * scale) / 2;
  const y = (height - (top + bottom) * scale) / 2;
  cameraWorld.style.transform = `translate(${x}px, ${y}px) scale(${scale})`;
}

function updateCamera(screen) {
  // The adapters decide when a session returns to standby. The camera only follows.
  const focused = screen !== "standby";
  if (cameraFocused === focused) return;
  cameraFocused = focused;
  cameraWorld.dataset.view = focused ? "interaction" : "idle";
  frameCamera();
}

function cameraPoint(x, y) {
  const rect = cameraWorld.getBoundingClientRect();
  const scale = rect.width / cameraWorld.offsetWidth;
  return {x:(x - rect.left) / scale, y:(y - rect.top) / scale};
}

window.addEventListener("resize", frameCamera);
