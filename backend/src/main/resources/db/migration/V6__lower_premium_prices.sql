-- Lower launch prices (paise): 1 month ₹100, 3 months ₹260 (₹40 less than three single months, about 13%).
-- Only plans still at their original V5 price are changed, so prices an admin already edited are kept.
UPDATE premium_plans
   SET price_minor = 10000,
       updated_at  = now()
 WHERE code = 'PREMIUM_1M' AND price_minor = 49900;

UPDATE premium_plans
   SET price_minor = 26000,
       description = 'Unlimited likes and see everyone who likes you. Save 13%.',
       updated_at  = now()
 WHERE code = 'PREMIUM_3M' AND price_minor = 119900;
