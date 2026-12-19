# E-Ticaret REST API

Java 21 + Spring Boot 3 + PostgreSQL + Redis ile geliştirilmiş e-ticaret backend'i:
ürün kataloğu, Redis'te tutulan sepet, stok kilitlemeli sipariş ve ödeme simülasyonu.

## Özellikler

- **Kimlik doğrulama:** JWT, BCrypt, `USER` / `ADMIN` rolleri, ilk admin ortam değişkeninden oluşturulur
- **Ürünler:** herkese açık katalog (sayfalama, arama, whitelist'li sıralama); ekleme/güncelleme/silme sadece ADMIN. Tek ürün sorgusu **Redis cache**'inde tutulur
- **Sepet:** **Redis hash** olarak saklanır, kullanıcıya özeldir, kullanılmayan sepet 7 gün sonra kendiliğinden silinir
- **Sipariş:** sepetten tek transaction ile oluşur; ürün satırları `SELECT ... FOR UPDATE` ile kilitlenir, stok asla eksiye düşmez
- **Ödeme simülasyonu:** kart doğrulama (Luhn, son kullanma), onay/ret, ödeme denemeleri kaydedilir; kart numarası ve CVV saklanmaz
- **Admin:** tüm siparişleri listeleme, `PAID → SHIPPED → DELIVERED` geçişleri
- Global hata yönetimi (tek JSON formatı), Swagger/OpenAPI, Flyway migration'ları, Docker Compose

## Mimari

```
com.shop
├── controller   HTTP katmanı (doğrulama + servis çağrısı, iş kuralı yok)
├── service      İş kuralları ve transaction sınırları (arayüz + implementasyon)
│                PaymentGateway arayüzü: simülatör yerine gerçek sağlayıcı takılabilir
├── repository   Spring Data JPA + RedisCartRepository (CartRepository arayüzü)
├── entity       User, Product, Order, OrderItem, Payment (durum geçişleri entity içinde)
├── dto          İstek/yanıt record'ları (entity'ler API'ye çıkmaz)
├── security     JWT servisi, filtre, UserDetails
├── config       Security, Cache (Redis), OpenAPI, Clock, AdminSeeder
└── exception    ApiError, özel exception'lar, GlobalExceptionHandler
```

## Önemli Tasarım Kararları

| Konu | Karar |
|------|-------|
| Para | Her yerde `BigDecimal`, veritabanında `NUMERIC(12,2)` |
| Stok yarışı | Ürünler artan `id` sırasıyla `PESSIMISTIC_WRITE` ile kilitlenir (deadlock önlenir). 10 eşzamanlı alıcı / 5 stok testi `ShopFlowIT` içinde |
| Fiyat | Sipariş satırı ürün adı ve fiyatın **kopyasını** tutar; sonradan fiyat değişse de eski sipariş değişmez |
| Çift ödeme | Sipariş satırı kilitlenir + veritabanında "sipariş başına tek APPROVED ödeme" kısmi unique index'i |
| Sepet temizliği | Redis sepeti, veritabanı transaction'ı **commit olduktan sonra** temizlenir |
| Cache tutarlılığı | Admin güncellemesi ve checkout/iptal sonrası ürün cache'i silinir; ayrıca 120 sn TTL |
| Yetki sızıntısı | Başkasının siparişi "bulunamadı" (404) döner, id denemesi yapılamaz |
| Sıralama | `?sort=` yalnızca izin verilen alanlarla çalışır |

## Çalıştırma Sırası

Gereksinimler: Docker + Docker Compose. Yerelde geliştirmek veya test çalıştırmak için ek olarak JDK 21 ve Maven 3.9+.

### 1) Ortam değişkenlerini hazırlayın

```bash
cp .env.example .env
openssl rand -base64 48        # çıktıyı .env içindeki JWT_SECRET alanına yapıştırın
```

`.env` içinde şunları doldurun: `DB_PASSWORD`, `REDIS_PASSWORD`, `JWT_SECRET`.
İlk admin için `ADMIN_USERNAME`, `ADMIN_EMAIL`, `ADMIN_PASSWORD` (en az 12 karakter) alanlarını da girin.

### 2) Önce testleri çalıştırın (önerilen)

```bash
mvn test        # birim + controller testleri, Docker gerekmez
mvn verify      # yukarıdakiler + PostgreSQL/Redis ile entegrasyon testi (Docker gerekir)
```

### 3a) Her şeyi Docker ile başlatın

```bash
docker compose up --build
```

Sıra otomatik: PostgreSQL ve Redis sağlıklı olunca uygulama başlar, Flyway tabloları oluşturur, admin kullanıcı eklenir.

### 3b) Ya da uygulamayı yerelde, altyapıyı Docker'da çalıştırın

```bash
docker compose up -d postgres redis
set -a; source .env; set +a
mvn spring-boot:run
```

### 4) Çalıştığını doğrulayın

- Sağlık: http://localhost:8080/actuator/health → `{"status":"UP"}`
- Swagger UI: http://localhost:8080/swagger-ui.html (sağ üstteki **Authorize** ile `Bearer` token girin)

### 5) Uçtan uca deneme

```bash
BASE=http://localhost:8080/api/v1
tok() { python3 -c 'import sys,json;print(json.load(sys.stdin)["accessToken"])'; }

# Admin girişi ve ürün ekleme
ADMIN=$(curl -s -X POST $BASE/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"<ADMIN_PASSWORD>"}' | tok)
curl -s -X POST $BASE/products -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
  -d '{"name":"Mechanical Keyboard","description":"75% layout","price":89.90,"stockQuantity":25}'

# Müşteri kaydı ve girişi
curl -s -X POST $BASE/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"alice","email":"alice@example.com","password":"S3curePass123","fullName":"Alice Doe"}'
USER=$(curl -s -X POST $BASE/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"alice","password":"S3curePass123"}' | tok)

# Sepet -> sipariş -> ödeme
curl -s $BASE/products
curl -s -X POST $BASE/cart/items -H "Authorization: Bearer $USER" -H 'Content-Type: application/json' \
  -d '{"productId":1,"quantity":2}'
curl -s -X POST $BASE/orders -H "Authorization: Bearer $USER"
curl -s -X POST $BASE/orders/1/payments -H "Authorization: Bearer $USER" -H 'Content-Type: application/json' \
  -d '{"cardNumber":"4242424242424242","cardHolder":"Alice Doe","expiryMonth":12,"expiryYear":2035,"cvv":"123"}'

# Admin kargolar
curl -s -X PUT $BASE/admin/orders/1/status -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
  -d '{"status":"SHIPPED"}'
```

**Test kartları:** `4242424242424242` onaylanır, `4000000000000002` reddedilir (402 döner, sipariş ödenebilir kalır).
Geçersiz Luhn numarası ve süresi dolmuş kart da reddedilir.

## API Özeti

| Metot | Yol | Yetki |
|-------|-----|-------|
| POST | `/auth/register`, `/auth/login` | Herkese açık |
| GET | `/users/me` | Giriş yapmış |
| GET | `/products`, `/products/{id}` | Herkese açık |
| POST / PUT / DELETE | `/products`, `/products/{id}` | ADMIN |
| GET / POST / PUT / DELETE | `/cart`, `/cart/items`, `/cart/items/{productId}` | Giriş yapmış |
| POST | `/orders` (checkout) | Giriş yapmış |
| GET | `/orders`, `/orders/{id}` | Giriş yapmış (kendi siparişleri) |
| POST | `/orders/{id}/cancel` | Giriş yapmış (sadece ödenmemiş sipariş, stok iade edilir) |
| POST / GET | `/orders/{id}/payments` | Giriş yapmış |
| GET | `/admin/orders`, `/admin/orders/{id}` | ADMIN |
| PUT | `/admin/orders/{id}/status` | ADMIN |

Tüm yollar `/api/v1` ile başlar. Durum kodları: 201 oluşturuldu, 400 doğrulama, 401 kimlik yok, 402 ödeme reddedildi, 403 yetki yok, 404 bulunamadı, 409 çakışma (stok yetersiz, geçersiz sipariş durumu), 503 Redis erişilemiyor.

## Testler

| Test | Kapsam |
|------|--------|
| `ProductTest`, `OrderTest` | Stok kuralları, toplam hesabı, fiyat kopyası, durum makinesi |
| `ProductServiceImplTest`, `CartServiceImplTest` | Arama, sepet kuralları, stok kontrolü, 50 ürün sınırı, silinmiş ürün temizliği |
| `OrderServiceImplTest` | Checkout, rollback senaryoları, iptal ve stok iadesi, başkasının siparişi, admin geçişleri |
| `PaymentServiceImplTest`, `SimulatedPaymentGatewayTest` | Onay/ret, çift ödeme, sahiplik, Luhn, son kullanma, limit |
| `*ControllerTest` (6 sınıf) | Durum kodları, doğrulama, rol kontrolü, hata gövdesi |
| `JwtServiceTest`, `JwtAuthenticationFilterTest`, `AuthServiceImplTest`, ... | Kimlik doğrulama katmanı |
| `ShopFlowIT` | Gerçek PostgreSQL + Redis: tam satın alma akışı, cache temizliği, iptal, rollback, **10 eşzamanlı alıcı / 5 stok** |
