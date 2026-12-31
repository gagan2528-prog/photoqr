# PhotoQR

Open-source camera → cloud → QR gallery. Photographer photo khichda hai, client QR scan karke apne phone te dekhda te download karda hai. Client nu koi app nahi chahidi.

*Open-source Android app + web gallery for live event photo delivery. Backend: Supabase. MIT licence.*

## Features
- Har event da alag QR code te link
- Phone camera ton lagataar khicho te upload
- Phone gallery ton kai photos chuno
- DSLR / mirrorless USB OTG (PTP) naal (experimental)
- Net band hove tan photos queue vich rehndiyan ne
- Client gallery har 8 second baad navian photos dikhaundi hai

## Setup (ik vaar)

### 1. Supabase (free plan)
1. supabase.com te project banao.
2. **SQL Editor** vich `supabase/schema.sql` poori paste karke **Run** karo.
3. **Authentication → Users → Add user**: apna email te password (auto confirm on).
4. **Authentication** settings vich **Allow new users to sign up** band karo. Zaroori hai, nahi tan koi vi account bana ke tuhadi storage vartega.
5. Project URL te **anon / publishable** key copy karo. `service_role` / `secret` key kade na varto.

### 2. GitHub te gallery
1. GitHub te navan **public** repository banao.
2. `gallery/config.js` vich URL te key bharo.
3. Code push karo (`.github` folder samet):
   ```
   git init -b main
   git add .
   git commit -m "PhotoQR"
   git remote add origin https://github.com/USERNAME/photoqr.git
   git push -u origin main
   ```
4. Repo **Settings → Pages → Source: GitHub Actions**. Fer **Actions → Gallery page → Run workflow**.
5. Gallery URL: `https://USERNAME.github.io/photoqr`

### 3. App
APK install karo (ya **Actions → Build APK** ton download), khol ke URL, key, gallery URL, email, password bharo.

## Camera jodna (Canon / Nikon / Sony)
Phone OTG support wala hove. Kujh phones (Oppo, Vivo, Realme) te Settings vich **OTG connection** on karna painda hai. Camera di cable + OTG adapter lagao, camera ON karo, app vich **DSLR connect** dabao te permission dio. "Camera connected" aaun ton baad photo khicho.

| Camera | Setting |
|---|---|
| Canon EOS | Camera da Wi-Fi band. Image quality JPEG ya RAW+JPEG |
| Nikon | JPEG ya RAW+JPEG, card vich save |
| Sony Alpha | USB Connection = **PC Remote**. PC Remote save destination = **PC+Camera** |

- Sirf JPEG upload hundi hai.
- Connect hon ton pehlan diyan photos upload nahi hundiyan.
- Har model te test nahi hoya; purane ya compact models vich farak ho sakda hai.
- Fuji te hor cameras lai sadharan PTP mode hai (experimental).

## Limits
- Upload de time app khulli rakho (background service nahi hai).
- Photos 2560 px tak chhotiyan karke upload hundiyan ne (original quality nahi).
- Jis kol link / QR hai, oh poori event gallery dekh sakda hai. Face search nahi hai.
- Supabase free plan di storage te bandwidth limit hai; apne plan di limit check karo. Purane events Supabase dashboard ton delete karo (Storage files vi).

## Build
- Android Studio: folder kholo, Run.
- Ubuntu, bina Android Studio: `./build.sh` (packages script de upar likhe ne).
