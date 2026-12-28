-- Synthetic merchant and physical SKU. Loaded only from the demo Compose mount.
INSERT INTO merchants(id,category,contact_email,contact_phone,country,created_at,currency_code,
 description,name,slug,merchant_status,updated_at)
VALUES(10001,'ELECTRONICS','owner@example.invalid','+218910000000','LY',now(),'LYD',
 'Local fixture','Demo','demo','Active',now()) ON CONFLICT DO NOTHING;
INSERT INTO merchant_subscriptions(merchant_id,status,trial_started_at,trial_ends_at,created_at,updated_at)
VALUES(10001,'Trialing',now(),now()+interval '10 years',now(),now()) ON CONFLICT DO NOTHING;
INSERT INTO storefronts(merchant_id,created_at,updated_at,schema_version,setup_status,status,published_at)
VALUES(10001,now(),now(),1,'Ready','Published',now()) ON CONFLICT DO NOTHING;
INSERT INTO products(id,merchant_id,name,slug,description,price,stock_quantity,product_status,featured,
 product_type,width_cm,length_cm,height_cm,allow_testing,allow_inspection,fragile,created_at,updated_at)
VALUES(10001,10001,'USB cable','usb-cable','Local checkout demo',10,500,'Active',false,
 'Physical',10,10,10,false,false,false,now(),now()) ON CONFLICT DO NOTHING;
