export const ACCEPTED_TYPES = ["image/jpeg", "image/png", "image/webp"];
const MAX_INPUT_BYTES = 25 * 1024 * 1024;
/** Server limit is MAX_IMAGE_SIZE (8 MB by default); larger photos are re-encoded in the browser first. */
const UPLOAD_LIMIT_BYTES = 7.5 * 1024 * 1024;
/** Longer side in pixels. Plenty for reading a label; keeps uploads fast and server memory low. */
const MAX_UPLOAD_SIDE = 3200;

export function validateImageFile(file) {
  if (!file) return "No file selected.";
  if (!ACCEPTED_TYPES.includes(file.type)) {
    return file.type === "image/heic" || file.type === "image/heif"
      ? "HEIC photos aren't supported yet. Please choose a JPEG, PNG or WEBP photo."
      : "Please choose a JPEG, PNG or WEBP photo.";
  }
  if (file.size > MAX_INPUT_BYTES) return "This photo is larger than 25 MB. Please choose a smaller one.";
  return null;
}

/** Decodes a File into an HTMLImageElement; rejects for corrupt or unreadable files. */
export function loadImage(file) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const image = new Image();
    image.onload = () => {
      URL.revokeObjectURL(url);
      if (!image.naturalWidth || !image.naturalHeight) {
        reject(new Error("This file could not be read as an image."));
        return;
      }
      resolve(image);
    };
    image.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error("This file could not be read as an image. It may be damaged."));
    };
    image.src = url;
  });
}

/**
 * Returns the file to upload: the original photo when it is small enough, otherwise a high-quality
 * JPEG re-encode with the longer side at most 3200 px, so large phone photos upload quickly.
 * The server validates and processes whatever it receives.
 */
export async function prepareUpload(file, image) {
  const longSide = Math.max(image.naturalWidth, image.naturalHeight);
  if (file.size <= UPLOAD_LIMIT_BYTES && longSide <= MAX_UPLOAD_SIDE) return file;
  const scale = Math.min(1, MAX_UPLOAD_SIDE / longSide);
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(image.naturalWidth * scale);
  canvas.height = Math.round(image.naturalHeight * scale);
  const context = canvas.getContext("2d");
  context.fillStyle = "#fff";
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.drawImage(image, 0, 0, canvas.width, canvas.height);
  const blob = await new Promise((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.9));
  if (!blob) return file;
  return new File([blob], (file.name || "label").replace(/\.[^.]+$/, "") + ".jpg", { type: "image/jpeg" });
}
