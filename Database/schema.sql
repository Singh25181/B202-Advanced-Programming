CREATE TABLE users (
 id TEXT PRIMARY KEY COLLATE NOCASE NOT NULL,
 name TEXT NOT NULL CHECK(length(trim(name)) > 0),
 role TEXT NOT NULL CHECK(role IN ('ADMIN','STAFF')),
 salt TEXT NOT NULL, hash TEXT NOT NULL,
 active INTEGER NOT NULL CHECK(active IN (0,1))
) STRICT;
CREATE TABLE categories (
 id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK(length(trim(name)) > 0)
) STRICT;
CREATE TABLE suppliers (
 id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK(length(trim(name)) > 0),
 email TEXT NOT NULL, phone TEXT NOT NULL
) STRICT;
CREATE TABLE products (
 id TEXT PRIMARY KEY COLLATE NOCASE NOT NULL,
 name TEXT NOT NULL CHECK(length(trim(name)) > 0),
 category TEXT NOT NULL REFERENCES categories(id),
 supplier TEXT NOT NULL REFERENCES suppliers(id),
 cost INTEGER NOT NULL CHECK(cost BETWEEN 0 AND 100000000),
 price INTEGER NOT NULL CHECK(price BETWEEN 0 AND 100000000),
 stock INTEGER NOT NULL CHECK(stock BETWEEN 0 AND 1000000),
 reorder INTEGER NOT NULL CHECK(reorder BETWEEN 0 AND 1000000),
 active INTEGER NOT NULL CHECK(active IN (0,1) AND (active = 1 OR stock = 0))
) STRICT;
CREATE TABLE purchases (
 id TEXT PRIMARY KEY NOT NULL, occurred TEXT NOT NULL, party TEXT NOT NULL,
 actor TEXT NOT NULL REFERENCES users(id), supplier TEXT REFERENCES suppliers(id)
) STRICT;
CREATE TABLE sales (
 id TEXT PRIMARY KEY NOT NULL, occurred TEXT NOT NULL, party TEXT NOT NULL,
 actor TEXT NOT NULL REFERENCES users(id)
) STRICT;
CREATE TABLE purchase_items (
 document TEXT NOT NULL REFERENCES purchases(id), position INTEGER NOT NULL CHECK(position >= 0),
 product TEXT NOT NULL REFERENCES products(id), name TEXT NOT NULL,
 quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 1000000),
 unit_price INTEGER NOT NULL CHECK(unit_price BETWEEN 0 AND 100000000),
 PRIMARY KEY(document, position), UNIQUE(document,product)
) STRICT;
CREATE TABLE sale_items (
 document TEXT NOT NULL REFERENCES sales(id), position INTEGER NOT NULL CHECK(position >= 0),
 product TEXT NOT NULL REFERENCES products(id), name TEXT NOT NULL,
 quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 1000000),
 unit_price INTEGER NOT NULL CHECK(unit_price BETWEEN 0 AND 100000000),
 PRIMARY KEY(document, position), UNIQUE(document,product)
) STRICT;
CREATE TABLE stock_movements (
 document TEXT NOT NULL, position INTEGER NOT NULL CHECK(position >= 0),
 kind TEXT NOT NULL CHECK(kind IN ('OPENING','ADJUSTMENT','SALE','PURCHASE')),
 occurred TEXT NOT NULL, party TEXT NOT NULL, actor TEXT NOT NULL REFERENCES users(id),
 product TEXT NOT NULL REFERENCES products(id), name TEXT NOT NULL,
 delta INTEGER NOT NULL CHECK(delta BETWEEN -1000000 AND 1000000 AND delta <> 0),
 unit_price INTEGER NOT NULL CHECK(unit_price BETWEEN 0 AND 100000000),
 purchase TEXT REFERENCES purchases(id), sale TEXT REFERENCES sales(id),
 CHECK((kind = 'PURCHASE' AND purchase IS NOT NULL AND purchase = document AND sale IS NULL AND delta > 0)
 OR (kind = 'SALE' AND sale IS NOT NULL AND sale = document AND purchase IS NULL AND delta < 0)
 OR (kind = 'OPENING' AND purchase IS NULL AND sale IS NULL AND delta > 0)
 OR (kind = 'ADJUSTMENT' AND purchase IS NULL AND sale IS NULL)),
 PRIMARY KEY(document,position)
) STRICT;
CREATE TABLE audit_logs (
 id TEXT PRIMARY KEY NOT NULL, occurred TEXT NOT NULL, actor TEXT NOT NULL REFERENCES users(id),
 action TEXT NOT NULL, detail TEXT NOT NULL
) STRICT;
CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL) STRICT;
CREATE INDEX products_category ON products(category);
CREATE INDEX products_supplier ON products(supplier);
CREATE INDEX purchases_supplier ON purchases(supplier,occurred);
CREATE INDEX sales_date ON sales(occurred);
CREATE INDEX movements_product ON stock_movements(product,occurred);
CREATE INDEX audit_date ON audit_logs(occurred);
