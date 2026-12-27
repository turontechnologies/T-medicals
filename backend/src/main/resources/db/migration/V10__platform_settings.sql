/* Platform settings (contract §16.6): the company behind T-Medical, its region and the starting fees for new
   hospitals. The one row gets the values the prototype seeds. */

ALTER TABLE platform_settings ADD
  name             NVARCHAR(120) NOT NULL CONSTRAINT df_platform_name DEFAULT 'T-Medical',
  legal_name       NVARCHAR(200) NOT NULL CONSTRAINT df_platform_legal_name DEFAULT 'T-Medical Technologies Ltd',
  rc_number        NVARCHAR(40)  NOT NULL CONSTRAINT df_platform_rc_number DEFAULT 'RC 1849203',
  support_email    NVARCHAR(200) NOT NULL CONSTRAINT df_platform_support_email DEFAULT 'support@tmedical.ng',
  support_phone    NVARCHAR(40)  NOT NULL CONSTRAINT df_platform_support_phone DEFAULT '0700 863 3425',
  website          NVARCHAR(200) NOT NULL CONSTRAINT df_platform_website DEFAULT 'https://tmedical.ng',
  address          NVARCHAR(400) NOT NULL CONSTRAINT df_platform_address DEFAULT '12B Admiralty Way, Lekki Phase 1, Lagos',
  currency         NVARCHAR(3)   NOT NULL CONSTRAINT df_platform_currency DEFAULT 'NGN'
                   CONSTRAINT ck_platform_currency CHECK (currency IN ('NGN', 'GHS', 'KES', 'USD')),
  timezone         NVARCHAR(40)  NOT NULL CONSTRAINT df_platform_timezone DEFAULT 'Africa/Lagos'
                   CONSTRAINT ck_platform_timezone CHECK (timezone IN ('Africa/Lagos', 'Africa/Accra', 'Africa/Nairobi')),
  default_reg_fee  BIGINT        NOT NULL CONSTRAINT df_platform_default_reg_fee DEFAULT 2000
                   CONSTRAINT ck_platform_default_reg_fee CHECK (default_reg_fee >= 0),
  default_general  BIGINT        NOT NULL CONSTRAINT df_platform_default_general DEFAULT 5000
                   CONSTRAINT ck_platform_default_general CHECK (default_general >= 0);
