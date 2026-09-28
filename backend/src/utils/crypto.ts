import CryptoJS from 'crypto-js';

const DES_KEY = CryptoJS.enc.Utf8.parse('38346591');

/**
 * Decrypts a JioSaavn DES-ECB encrypted media URL into the direct CDN stream URL.
 *
 * @param encryptedUrl Base64-encoded encrypted string from more_info.encrypted_media_url
 * @returns Decrypted HTTP URL or null if invalid/decryption fails
 */
export function decryptMediaUrl(encryptedUrl: string | null | undefined): string | null {
  if (!encryptedUrl || typeof encryptedUrl !== 'string' || encryptedUrl.trim() === '') {
    return null;
  }
  try {
    const cipherParams = CryptoJS.lib.CipherParams.create({
      ciphertext: CryptoJS.enc.Base64.parse(encryptedUrl.trim())
    });
    const decrypted = CryptoJS.DES.decrypt(
      cipherParams,
      DES_KEY,
      {
        mode: CryptoJS.mode.ECB,
        padding: CryptoJS.pad.Pkcs7
      }
    );
    const url = decrypted.toString(CryptoJS.enc.Utf8);
    return url && url.startsWith('http') ? url : null;
  } catch (_err) {
    return null;
  }
}

/**
 * Transforms a base decrypted JioSaavn CDN audio URL to the desired bitrate.
 *
 * Typically, JioSaavn returns a _96.mp4 stream.
 * If 320kbps is available, replacing _96.mp4 with _320.mp4 yields the 320kbps stream.
 * If 160kbps is requested or 320 is false, _160.mp4 yields the 160kbps stream.
 *
 * @param url Decrypted CDN URL
 * @param has320 Whether the upstream metadata specifies 320kbps availability
 * @param targetBitrate Desired bitrate: 320, 160, or 96
 */
export function selectBitrateUrl(
  url: string | null,
  has320: boolean = true,
  targetBitrate: 320 | 160 | 96 = 320
): string | null {
  if (!url) return null;

  if (targetBitrate === 320 && has320) {
    return url.replace(/_[0-9]+(\.[a-zA-Z0-9]+)$/, '_320$1');
  }

  if (targetBitrate >= 160) {
    return url.replace(/_[0-9]+(\.[a-zA-Z0-9]+)$/, '_160$1');
  }

  return url;
}

/**
 * Upgrades JioSaavn thumbnail images to high-resolution (500x500).
 */
export function upgradeArtworkUrl(imageUrl: string | null | undefined): string {
  if (!imageUrl) return '';
  return imageUrl
    .replace('150x150', '500x500')
    .replace('50x50', '500x500')
    .replace('http://', 'https://');
}
