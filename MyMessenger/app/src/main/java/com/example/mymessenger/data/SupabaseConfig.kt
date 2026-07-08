package com.example.mymessenger.data

// Настройки Supabase Storage — сервиса хранения файлов (замена Cloudinary/Firebase Storage).
// Supabase полностью бесплатен для небольшого приложения, карту не просит.
//
// ЧТО СДЕЛАТЬ:
// 1. Зайди на https://supabase.com и зарегистрируйся (email или GitHub, без карты)
// 2. New Project -> впиши любое имя, придумай пароль от базы (просто сохрани его куда-нибудь),
//    выбери любой регион -> Create. Подожди 1-2 минуты, пока проект создастся
// 3. Слева в меню зайди в Project Settings (шестерёнка внизу) -> API
// 4. Скопируй "Project URL" -> вставь вместо SUPABASE_URL ниже
// 5. Скопируй ключ "anon public" -> вставь вместо SUPABASE_ANON_KEY ниже
// 6. Слева в меню открой Storage -> New bucket -> имя строго "media" -> включи
//    переключатель "Public bucket" -> Create bucket
// 7. Открой созданный bucket "media" -> вкладка Policies -> New Policy ->
//    "For full customization" (внизу списка шаблонов):
//      - Policy name: любое, например "public upload"
//      - Allowed operation: отметь INSERT
//      - Target roles: anon, authenticated
//      - USING/WITH CHECK expression: bucket_id = 'media'
//    -> Save policy
//    (без этого шага загрузка файлов будет падать с ошибкой 403)
object SupabaseConfig {
    const val SUPABASE_URL = "https://zzlvroenkppytwfskjbl.supabase.co"
    const val SUPABASE_ANON_KEY = "sb_publishable_aLaNqXyJviLczxFn9HSFow_ZbjUunXW"
    const val BUCKET = "media"
}
