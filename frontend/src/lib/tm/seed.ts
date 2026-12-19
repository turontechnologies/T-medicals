/**
 * T-Medical sample data.
 *
 * Built by running the real core actions with a fake clock, so every bill,
 * payment, task and audit entry is consistent with the business rules.
 * Only used by the in-browser demo store; the backend seeds its own data
 * (see docs/backend-handoff.md, "Seed data").
 *
 * Author: Adedara Samuel
 */
import type { PaymentMethod, PrescriptionInput, Session, TMState } from "@/types/domain";

import * as C from "./core";

type Notes = { complaint: string; history: string; exam: string; diagnosis: string; notes: string };

export function seed() {
  const S: TMState = C.getState();
  const NOW = Date.now();
  const at = (daysAgo: number, h = 10, m = 0) => {
    const d = new Date(NOW);
    d.setDate(d.getDate() - daysAgo);
    d.setHours(h, m, 0, 0);
    return d;
  };
  const ago = (min: number) => new Date(NOW - min * 60000);
  const when = (d: Date | string) => C.seedTools.setClock(d);
  const as = (staffId: string) => C.seedTools.actAs({ kind: "staff", id: staffId });
  const SUPER: Session = { kind: "super", id: "SA-001" };

  /* ---------- Platform: info, commission, roles and users ---------- */
  S.platform = {
    name: "T-Medical",
    legalName: "T-Medical Technologies Ltd",
    rcNumber: "RC 1849203",
    supportEmail: "support@tmedical.ng",
    supportPhone: "0700 863 3425",
    website: "https://tmedical.ng",
    address: "12B Admiralty Way, Lekki Phase 1, Lagos",
    currency: "NGN",
    timezone: "Africa/Lagos",
    commission: {
      type: "percent",
      rate: 2.5,
      cap: 5000,
      fixed: 150,
      appliesTo: "All hospital payments",
      settlement: "Weekly",
    },
  };
  S.platformRoles = [
    {
      id: "PR-01",
      name: "Super Admin",
      locked: true,
      description: "Full access to the platform.",
      perms: { dashboard: 1, hospitals: 3, finance: 3, patients: 1, settings: 3 },
    },
    {
      id: "PR-02",
      name: "Operations",
      description: "Onboards and supports hospitals.",
      perms: { dashboard: 1, hospitals: 2, finance: 1, patients: 1, settings: 1 },
    },
    {
      id: "PR-03",
      name: "Finance",
      description: "Tracks commission and hospital collections.",
      perms: { dashboard: 1, hospitals: 1, finance: 3, patients: 0, settings: 1 },
    },
    {
      id: "PR-04",
      name: "Support",
      description: "Answers hospital questions. Read-only.",
      perms: { dashboard: 1, hospitals: 1, finance: 0, patients: 0, settings: 0 },
    },
  ];
  S.superAdmins.push(
    {
      id: "SA-001",
      name: "Temitope Ajayi",
      email: "temitope@tmedical.ng",
      phone: "0803 400 1122",
      roleId: "PR-01",
      status: "Active",
      lastSignIn: at(0, 8, 12).toISOString(),
      createdAt: at(420).toISOString(),
    },
    {
      id: "SA-002",
      name: "Femi Oladipo",
      email: "femi@tmedical.ng",
      phone: "0809 221 7788",
      roleId: "PR-01",
      status: "Active",
      lastSignIn: at(1, 17, 40).toISOString(),
      createdAt: at(420).toISOString(),
    },
    {
      id: "SA-003",
      name: "Chiamaka Obi",
      email: "chiamaka@tmedical.ng",
      phone: "0812 554 0091",
      roleId: "PR-02",
      status: "Active",
      lastSignIn: at(0, 9, 5).toISOString(),
      createdAt: at(300).toISOString(),
    },
    {
      id: "SA-004",
      name: "Ahmed Bello",
      email: "ahmed@tmedical.ng",
      phone: "0806 117 3320",
      roleId: "PR-03",
      status: "Active",
      lastSignIn: at(3, 11, 20).toISOString(),
      createdAt: at(200).toISOString(),
    },
    {
      id: "SA-005",
      name: "Ruth Okon",
      email: "ruth@tmedical.ng",
      phone: "0705 889 2210",
      roleId: "PR-04",
      status: "Disabled",
      lastSignIn: at(60, 14, 0).toISOString(),
      createdAt: at(250).toISOString(),
    },
    {
      id: "SA-006",
      name: "David Eze",
      email: "david@tmedical.ng",
      phone: "",
      roleId: "PR-04",
      status: "Invited",
      lastSignIn: null,
      createdAt: at(2).toISOString(),
    },
  );

  /* Simple generated artwork so records have a logo or photo (real uploads replace these) */
  const svgUri = (svg: string) => "data:image/svg+xml;charset=utf-8," + encodeURIComponent(svg);
  const logo = (code: string, bg: string, fg: string, shape: "cross" | "heart" | "person") =>
    svgUri(
      `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120"><rect width="120" height="120" rx="24" fill="${bg}"/>` +
        (shape === "cross"
          ? `<path d="M50 26h20v24h24v20H70v24H50V70H26V50h24z" fill="${fg}" opacity=".95"/>`
          : shape === "heart"
            ? `<path d="M60 92 30 62a17 17 0 0 1 30-22 17 17 0 0 1 30 22z" fill="${fg}"/><path d="M36 60h14l6-10 8 18 6-8h14" fill="none" stroke="${bg}" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/>`
            : `<circle cx="60" cy="52" r="24" fill="none" stroke="${fg}" stroke-width="8"/><path d="M28 92c10-12 54-12 64 0" stroke="${fg}" stroke-width="8" fill="none" stroke-linecap="round"/>`) +
        `<text x="60" y="112" font-family="Arial,sans-serif" font-size="13" font-weight="700" fill="${fg}" text-anchor="middle" letter-spacing="2">${code}</text></svg>`,
    );
  const SKIN = ["#8d5524", "#a0662f", "#6b3e1f", "#c68642", "#7a4a26", "#58331a"];
  const BG = ["#dbe8fb", "#f8e3d4", "#d8f1ea", "#fbeec9", "#f6dbe7", "#e4def8"];
  const CLOTH = ["#1f56c9", "#0b8197", "#9a3d6b", "#3d6b2f", "#6a4ce2", "#c25b2a", "#334155"];
  const portrait = (i: number, sex: string) => {
    const sk = SKIN[i % SKIN.length];
    const hair = "#1b130d";
    const f = sex === "Female";
    return svgUri(
      `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120"><rect width="120" height="120" fill="${BG[i % BG.length]}"/>` +
        (f ? `<ellipse cx="60" cy="50" rx="31" ry="33" fill="${hair}"/>` : "") +
        `<path d="M14 120c4-26 22-36 46-36s42 10 46 36z" fill="${CLOTH[i % CLOTH.length]}"/><rect x="50" y="68" width="20" height="20" rx="8" fill="${sk}"/>` +
        `<ellipse cx="60" cy="52" rx="22" ry="25" fill="${sk}"/>` +
        (f
          ? `<path d="M37 50c0-20 12-29 23-29s23 9 23 29c-5-10-14-15-23-15s-18 5-23 15z" fill="${hair}"/>${i % 2 ? `<circle cx="60" cy="22" r="10" fill="${hair}"/>` : ""}`
          : `<path d="M38 46c0-16 10-23 22-23s22 7 22 23c-4-7-12-10-22-10s-18 3-22 10z" fill="${hair}"/>${i % 3 === 0 ? `<path d="M44 66c6 10 26 10 32 0" stroke="${hair}" stroke-width="5" fill="none" opacity=".75"/>` : ""}`) +
        `</svg>`,
    );
  };

  /* ---------- Hospitals ---------- */
  const HOSPS = [
    {
      code: "HSH",
      name: "Harmony Specialist Hospital",
      reg: "LSMOH/HF/2019/0412",
      address: "14 Adeola Odeku Street, Victoria Island",
      city: "Lagos",
      state: "Lagos",
      phone: "0812 455 2210",
      email: "info@harmonyspecialist.ng",
      admins: [
        {
          name: "Tunde Bakare",
          email: "tunde.bakare@harmonyspecialist.ng",
          phone: "0803 221 9845",
        },
      ],
      beds: 60,
      type: "Specialist hospital",
      website: "https://harmonyspecialist.ng",
      logo: logo("HSH", "#1f56c9", "#ffffff", "cross"),
    },
    {
      code: "CMC",
      name: "Crestview Medical Centre",
      reg: "FCT/HHSS/2017/0981",
      address: "Plot 22, Aminu Kano Crescent, Wuse 2",
      city: "Abuja",
      state: "FCT",
      phone: "0909 118 4477",
      email: "hello@crestviewmed.ng",
      admins: [
        { name: "Aisha Lawal", email: "aisha.lawal@crestviewmed.ng", phone: "0806 330 1288" },
      ],
      beds: 40,
      type: "General hospital",
      website: "https://crestviewmed.ng",
      logo: logo("CMC", "#0b8197", "#ffffff", "heart"),
    },
    {
      code: "LKS",
      name: "Lakeside Clinic",
      reg: "RSMOH/PHC/2021/0153",
      address: "7 Aba Road, GRA Phase 2",
      city: "Port Harcourt",
      state: "Rivers",
      phone: "0703 552 9031",
      email: "care@lakesideclinic.ng",
      admins: [
        { name: "Ebiere Daniels", email: "ebiere@lakesideclinic.ng", phone: "0817 664 0021" },
      ],
      beds: 18,
      type: "Clinic",
      website: "",
      logo: logo("LKS", "#fbeec9", "#9a6400", "person"),
    },
  ];
  const hosp = HOSPS.map((h, i) => {
    when(at(400 - i * 90));
    C.seedTools.actAs(SUPER);
    const x = C.onboardHospital(h);
    when(at(398 - i * 90));
    C.setHospitalStatus(x.id, "Active");
    return x;
  });
  const [H1, H2, H3] = hosp.map((h) => h.id);

  /* ---------- Staff ---------- */
  type StaffRow = [string, string, string, string[], string, string, string, string, number];
  const addStaff = (h: string, list: StaffRow[]) => {
    const admin = S.staff.find((s) => s.hospitalId === h && s.roleId === `${h}-admin`)!;
    Object.assign(admin, {
      sex: h === "H-001" ? "Male" : "Female",
      employedAt: C.day(at(380)),
      account: { status: "Active", lastSignIn: at(0, 8, 2).toISOString() },
    });
    as(admin.id);
    return list.map(([name, title, roleKey, depts, sex, licence, email, phone, yrs]) => {
      when(at(370));
      const s = C.saveStaff({
        name,
        title,
        roleId: `${h}-${roleKey}`,
        departments: depts as never,
        sex,
        licence,
        email,
        phone,
        employedAt: C.day(at(yrs * 365)),
      });
      s.account = {
        status: "Active",
        lastSignIn: at(Math.floor(Math.random() * 3), 8, 30).toISOString(),
      };
      return s.id;
    });
  };
  const [REC, D1, D2, PH, LAB, ACC, REC2, D3, PH2] = addStaff(H1, [
    [
      "Grace Eze",
      "Front Desk Officer",
      "reception",
      ["Counter / Reception"],
      "Female",
      "",
      "grace.eze@harmonyspecialist.ng",
      "0816 773 2201",
      3,
    ],
    [
      "Dr. Ifeoma Nwosu",
      "Consultant Physician",
      "doctor",
      ["Consultation"],
      "Female",
      "MDCN/2011/33871",
      "ifeoma.nwosu@harmonyspecialist.ng",
      "0803 551 9020",
      6,
    ],
    [
      "Dr. Kunle Adeyemi",
      "Medical Officer",
      "doctor",
      ["Consultation"],
      "Male",
      "MDCN/2018/52114",
      "kunle.adeyemi@harmonyspecialist.ng",
      "0810 442 7781",
      2,
    ],
    [
      "Bisi Lawal",
      "Chief Pharmacist",
      "pharmacist",
      ["Pharmacy"],
      "Female",
      "PCN/2013/014522",
      "bisi.lawal@harmonyspecialist.ng",
      "0802 117 6634",
      5,
    ],
    [
      "Yusuf Bello",
      "Medical Lab Scientist",
      "lab",
      ["Laboratory"],
      "Male",
      "MLSCN/2016/08812",
      "yusuf.bello@harmonyspecialist.ng",
      "0706 228 1190",
      4,
    ],
    [
      "Ngozi Okafor",
      "Accountant",
      "accounts",
      ["Finance"],
      "Female",
      "",
      "ngozi.okafor@harmonyspecialist.ng",
      "0805 990 3412",
      3,
    ],
    [
      "Emeka Obi",
      "Front Desk Officer",
      "reception",
      ["Counter / Reception"],
      "Male",
      "",
      "emeka.obi@harmonyspecialist.ng",
      "0813 662 0045",
      1,
    ],
    [
      "Dr. Zainab Musa",
      "Paediatrician",
      "doctor",
      ["Consultation"],
      "Female",
      "MDCN/2015/41207",
      "zainab.musa@harmonyspecialist.ng",
      "0814 007 3381",
      2,
    ],
    [
      "Tolu Ojo",
      "Pharmacy Technician",
      "pharmacist",
      ["Pharmacy"],
      "Male",
      "PCN/2020/031007",
      "tolu.ojo@harmonyspecialist.ng",
      "0901 552 6610",
      1,
    ],
  ]);
  const ADMIN = "HSH-ST001";
  const [C_REC, C_D1, C_PH] = addStaff(H2, [
    [
      "Halima Sani",
      "Front Desk Officer",
      "reception",
      ["Counter / Reception"],
      "Female",
      "",
      "halima@crestviewmed.ng",
      "0803 448 2290",
      2,
    ],
    [
      "Dr. Chidi Okeke",
      "Medical Officer",
      "doctor",
      ["Consultation"],
      "Male",
      "MDCN/2016/44120",
      "chidi.okeke@crestviewmed.ng",
      "0806 120 5521",
      3,
    ],
    [
      "Ruth Adamu",
      "Pharmacist",
      "pharmacist",
      ["Pharmacy"],
      "Female",
      "PCN/2017/022310",
      "ruth.adamu@crestviewmed.ng",
      "0809 772 1100",
      3,
    ],
    [
      "Samuel Etim",
      "Lab Scientist",
      "lab",
      ["Laboratory"],
      "Male",
      "MLSCN/2019/10022",
      "samuel.etim@crestviewmed.ng",
      "0705 331 2210",
      2,
    ],
  ]);
  const [L_REC, L_D1] = addStaff(H3, [
    [
      "Blessing Amadi",
      "Receptionist",
      "reception",
      ["Counter / Reception"],
      "Female",
      "",
      "blessing@lakesideclinic.ng",
      "0814 663 2001",
      1,
    ],
    [
      "Dr. Tari Ekiye",
      "General Practitioner",
      "doctor",
      ["Consultation", "Pharmacy"],
      "Male",
      "MDCN/2019/55601",
      "tari.ekiye@lakesideclinic.ng",
      "0817 551 9000",
      1,
    ],
  ]);

  /* ---------- Drug stock ---------- */
  const expiry = (days: number) => C.day(at(-days));
  type DrugRow = [string, string, string, number, number, number, number];
  const DRUGS: DrugRow[] = [
    ["Paracetamol 500mg", "Analgesic", "tablet", 20, 2400, 300, 540],
    ["Amoxicillin 500mg", "Antibiotic", "capsule", 60, 900, 200, 410],
    ["Artemether/Lumefantrine 80/480", "Antimalarial", "pack", 1800, 40, 15, 300],
    ["Ciprofloxacin 500mg", "Antibiotic", "tablet", 80, 300, 100, 365],
    ["Metformin 500mg", "Antidiabetic", "tablet", 30, 1200, 300, 500],
    ["Amlodipine 5mg", "Antihypertensive", "tablet", 40, 600, 150, 420],
    ["Lisinopril 10mg", "Antihypertensive", "tablet", 55, 18, 100, 380],
    ["Omeprazole 20mg", "Antacid", "capsule", 45, 500, 120, 330],
    ["Ibuprofen 400mg", "Analgesic", "tablet", 25, 1500, 300, 610],
    ["Vitamin C 100mg", "Supplement", "tablet", 10, 3000, 500, 700],
    ["Folic Acid 5mg", "Supplement", "tablet", 8, 0, 300, 600],
    ["Oral Rehydration Salts", "Rehydration", "sachet", 150, 220, 60, 480],
    ["Benylin Cough Syrup 100ml", "Cough & cold", "bottle", 1500, 35, 20, 250],
    ["Metronidazole 400mg", "Antibiotic", "tablet", 30, 700, 150, 45],
    ["Ceftriaxone 1g", "Antibiotic", "vial", 1200, 60, 20, 280],
    ["Loratadine 10mg", "Antihistamine", "tablet", 35, 400, 100, 520],
    ["Diclofenac 50mg", "Analgesic", "tablet", 30, 12, 100, 300],
    ["Chloroquine 250mg", "Antimalarial", "tablet", 15, 80, 50, -20],
    ["Ferrous Sulphate 200mg", "Supplement", "tablet", 10, 1000, 200, 450],
    ["Salbutamol Inhaler", "Respiratory", "inhaler", 2500, 25, 10, 400],
  ];
  const addDrugs = (adminId: string, list: DrugRow[], factor = 1) => {
    as(adminId);
    when(at(360));
    return list.map(
      ([name, category, unit, price, qty, reorder, exp]) =>
        C.saveDrug({
          name,
          category,
          unit,
          price,
          qty: Math.round(qty * factor) + 2000,
          reorder,
          expiry: expiry(exp),
        }).id,
    );
  };
  const dr = addDrugs(ADMIN, DRUGS);
  const DG: Record<string, string> = Object.fromEntries(
    DRUGS.map((d, i) => [d[0].split(" ")[0].toLowerCase(), dr[i]]),
  );
  addDrugs("CMC-ST001", DRUGS.slice(0, 12), 0.6);
  addDrugs("LKS-ST001", DRUGS.slice(0, 8), 0.4);

  /* ---------- Patients ---------- */
  type Person = [
    string,
    string,
    string,
    string,
    string,
    string[],
    { provider: string; number: string } | null,
  ];
  const PEOPLE: Person[] = [
    [
      "Chinwe Okonkwo",
      "Female",
      "1986-04-12",
      "AB+",
      "AA",
      ["Penicillin"],
      { provider: "AXA Mansard", number: "AXA-2210984" },
    ],
    ["Babatunde Alabi", "Male", "1974-09-03", "O+", "AS", [], null],
    [
      "Fatima Garba",
      "Female",
      "1995-01-27",
      "B+",
      "AA",
      [],
      { provider: "Hygeia HMO", number: "HYG-118202" },
    ],
    ["Olumide Johnson", "Male", "1990-11-15", "O-", "AA", ["Sulfa drugs"], null],
    ["Adaeze Nnamdi", "Female", "2012-06-09", "A+", "AS", [], null],
    [
      "Ibrahim Yusuf",
      "Male",
      "1968-02-20",
      "B-",
      "AA",
      [],
      { provider: "Reliance HMO", number: "RHM-55019" },
    ],
    ["Kemi Adebayo", "Female", "1999-08-30", "O+", "AA", [], null],
    ["Peter Okafor", "Male", "1981-12-01", "A-", "AA", ["Aspirin"], null],
    [
      "Hauwa Mohammed",
      "Female",
      "1977-03-18",
      "O+",
      "AS",
      [],
      { provider: "AXA Mansard", number: "AXA-3301175" },
    ],
    ["Daniel Ekong", "Male", "2001-05-22", "B+", "AA", [], null],
    ["Folake Ogunleye", "Female", "1992-10-07", "AB-", "AA", [], null],
    [
      "Musa Danjuma",
      "Male",
      "1959-07-14",
      "O+",
      "AA",
      ["Codeine"],
      { provider: "Hygeia HMO", number: "HYG-229331" },
    ],
    ["Esther Bassey", "Female", "1988-02-02", "A+", "AS", [], null],
    ["Chukwuemeka Eze", "Male", "1996-09-25", "O+", "AA", [], null],
  ];
  const streets = [
    "Allen Avenue, Ikeja",
    "Admiralty Way, Lekki",
    "Herbert Macaulay Way, Yaba",
    "Awolowo Road, Ikoyi",
    "Ozumba Mbadiwe Avenue, VI",
    "Bode Thomas Street, Surulere",
    "Opebi Road, Ikeja",
  ];
  const newPatient = (
    h: string,
    recId: string,
    i: number,
    person: Person,
    daysAgo: number,
    method: PaymentMethod | null = "Cash",
  ) => {
    const [name, sex, dob, blood, genotype, allergies, hmo] = person;
    const first = name.split(" ")[0].toLowerCase();
    const last = name.split(" ").pop()!.toLowerCase();
    when(at(daysAgo, 8, 40 + (i % 15)));
    as(recId);
    const p = C.registerPatient({
      name,
      sex,
      dob,
      phone: `0${[803, 806, 810, 813, 816, 902, 705][i % 7]} ${100 + ((i * 37) % 900)} ${1000 + ((i * 917) % 9000)}`,
      email: i % 3 ? `${first}.${last}@gmail.com` : "",
      address: `${10 + i * 3} ${streets[i % streets.length]}`,
      nok: {
        name: `${["Mrs", "Mr", "Dr"][i % 3]} ${name.split(" ").pop()}`,
        relationship: ["Spouse", "Parent", "Sibling"][i % 3],
        phone: `0809 ${200 + i} ${4400 + i * 11}`,
      },
      blood,
      genotype,
      allergies,
      hmo,
    });
    if (method) {
      when(at(daysAgo, 8, 50 + (i % 9)));
      if (method === "Online")
        C.recordPayment(p.registrationBillId!, {
          amount: C.fees(h).registration,
          method: "Online",
          reference: `PSK_${9000 + i}`,
          verified: true,
        });
      else
        C.recordPayment(p.registrationBillId!, {
          amount: C.fees(h).registration,
          method,
          reference: method === "Cash" ? "" : `REF${7700 + i}`,
        });
    }
    return p;
  };
  const pay = (billId: string, method: PaymentMethod = "Cash", amount?: number) => {
    const t = C.totals(C.bill(billId));
    if (method === "Online")
      return C.recordPayment(billId, {
        amount: amount || t.balance,
        method,
        reference: `PSK_${Math.floor(Math.random() * 90000)}`,
        verified: true,
      });
    return C.recordPayment(billId, {
      amount: amount || t.balance,
      method,
      reference: method === "Cash" ? "" : `REF${Math.floor(Math.random() * 90000)}`,
    });
  };

  const VITALS = (i: number) => ({
    bp: `${110 + ((i * 7) % 40)}/${70 + ((i * 3) % 20)}`,
    temp: (36.5 + ((i * 3) % 18) / 10).toFixed(1),
    pulse: 68 + ((i * 5) % 30),
    weight: 55 + ((i * 7) % 40),
  });
  /** A complete visit: book, pay, consult, complete with referrals. */
  const visit = ({
    rec = REC,
    doc = D1,
    p,
    daysAgo,
    hh = 10,
    type = "general",
    method = "Cash" as PaymentMethod,
    notes,
    rx: rxs = [] as PrescriptionInput[],
    tests = [] as string[],
  }: {
    h?: string;
    rec?: string;
    doc?: string;
    p: { id: string };
    daysAgo: number;
    hh?: number;
    type?: string;
    method?: PaymentMethod;
    notes: Notes;
    rx?: PrescriptionInput[];
    tests?: string[];
  }) => {
    when(at(daysAgo, hh, 5));
    as(rec);
    const c = C.bookConsultation(p.id, type, doc);
    when(at(daysAgo, hh, 12));
    pay(c.billId!, method);
    when(at(daysAgo, hh, 40));
    as(doc);
    C.startConsultation(c.id);
    when(at(daysAgo, hh + 1, 5));
    C.completeConsultation(
      c.id,
      { vitals: VITALS(daysAgo + hh), ...notes },
      { prescription: rxs, tests },
    );
    return c;
  };
  const NOTES: Record<string, Notes> = {
    malaria: {
      complaint: "Fever, headache and body aches for 3 days",
      history: "Intermittent fever, worse at night. No travel. Sleeps without a net.",
      exam: "Febrile, mild pallor. Chest clear. Abdomen soft.",
      diagnosis: "Uncomplicated malaria",
      notes: "Advise hydration and rest. Return if vomiting or confusion.",
    },
    htn: {
      complaint: "Routine blood pressure review",
      history: "Known hypertensive for 6 years on amlodipine. Occasional headaches.",
      exam: "Alert, not in distress. Heart sounds normal.",
      diagnosis: "Essential hypertension, suboptimally controlled",
      notes: "Reduce salt intake. Add lisinopril. Review in 4 weeks.",
    },
    uti: {
      complaint: "Painful urination and frequency for 2 days",
      history: "No previous episodes. No fever.",
      exam: "Suprapubic tenderness. No loin tenderness.",
      diagnosis: "Lower urinary tract infection",
      notes: "Increase fluid intake.",
    },
    dm: {
      complaint: "Increased thirst and frequent urination",
      history: "Family history of diabetes. Weight gain over 2 years.",
      exam: "BMI 31. Otherwise normal.",
      diagnosis: "Type 2 diabetes mellitus (new diagnosis)",
      notes: "Diet counselling given. Start metformin. Repeat FBS in 3 months.",
    },
    urti: {
      complaint: "Cough, sore throat and catarrh for 5 days",
      history: "No difficulty breathing.",
      exam: "Inflamed pharynx. Chest clear.",
      diagnosis: "Upper respiratory tract infection",
      notes: "Steam inhalation. Return if breathing difficulty.",
    },
    gastritis: {
      complaint: "Upper abdominal pain after meals",
      history: "Two months of epigastric pain, relieved by antacids. Uses ibuprofen often.",
      exam: "Epigastric tenderness, no guarding.",
      diagnosis: "Gastritis, likely NSAID-related",
      notes: "Stop ibuprofen. Small frequent meals.",
    },
    typhoid: {
      complaint: "Fever and abdominal discomfort for a week",
      history: "Step-ladder fever, loss of appetite.",
      exam: "Febrile, coated tongue, mild abdominal tenderness.",
      diagnosis: "Suspected enteric fever",
      notes: "Await Widal and FBC before confirming.",
    },
    checkup: {
      complaint: "General health check",
      history: "No complaints. Pre-employment medical.",
      exam: "Normal examination.",
      diagnosis: "Healthy adult",
      notes: "Fit for work.",
    },
    asthma: {
      complaint: "Wheeze and chest tightness at night",
      history: "Childhood asthma, no inhaler for a year.",
      exam: "Scattered wheeze bilaterally.",
      diagnosis: "Asthma, partially controlled",
      notes: "Inhaler technique taught.",
    },
  };
  const rx = (
    key: string,
    qty: number,
    dose: string,
    freq: string,
    duration: string,
  ): PrescriptionInput => ({ drugId: DG[key], qty, dose, freq, duration });

  const P = PEOPLE.slice(0, 13).map((person, i) =>
    newPatient(
      H1,
      REC,
      i,
      person,
      [180, 160, 140, 120, 100, 90, 80, 70, 60, 50, 40, 30, 20, 0][i],
      i % 4 === 1 ? "Online" : i % 4 === 2 ? "POS" : "Cash",
    ),
  );

  // ----- Past visits with completed pharmacy and lab work -----
  type Res = { value: string; flag: string; comment?: string };
  const done = (
    c: { pharmacyTaskId?: string; labTaskId?: string; completedAt?: string },
    {
      rxMethod = "Cash" as PaymentMethod,
      labMethod = "Cash" as PaymentMethod,
      results = [] as Res[],
      labBy = LAB,
      phBy = PH,
    },
  ) => {
    const base = new Date(c.completedAt!).getTime();
    if (c.pharmacyTaskId) {
      const t = C.pharmTask(c.pharmacyTaskId);
      when(new Date(base + 20 * 60000));
      as(REC);
      pay(t.billId!, rxMethod);
      when(new Date(base + 40 * 60000));
      as(phBy);
      C.dispense(t.id, Object.fromEntries(t.items.map((it, k) => [k, it.billQty])));
    }
    if (c.labTaskId) {
      const t = C.labTask(c.labTaskId);
      when(new Date(base + 25 * 60000));
      as(REC);
      pay(t.billId!, labMethod);
      when(new Date(base + 60 * 60000));
      as(labBy);
      C.startLab(t.id);
      t.tests.forEach((_x, k) => {
        when(new Date(base + (120 + k * 15) * 60000));
        C.enterResult(t.id, k, results[k] || { value: "Normal", flag: "Normal", comment: "" });
      });
      C.completeLab(t.id);
    }
  };
  const v1 = visit({
    p: P[0],
    daysAgo: 175,
    notes: NOTES.malaria,
    rx: [
      rx("artemether/lumefantrine", 1, "4 tablets", "Twice daily", "3 days"),
      rx("paracetamol", 18, "1g", "Three times daily", "3 days"),
    ],
    tests: ["mp", "fbc"],
  });
  done(v1, {
    results: [
      { value: "Seen (++)", flag: "Abnormal", comment: "P. falciparum" },
      { value: "Hb 11.2 g/dL, WBC 7.1", flag: "Low", comment: "Mild anaemia" },
    ],
  });
  const v2 = visit({
    p: P[1],
    daysAgo: 150,
    type: "specialist",
    notes: NOTES.htn,
    rx: [
      rx("amlodipine", 30, "5mg", "Once daily", "30 days"),
      rx("lisinopril", 30, "10mg", "Once daily", "30 days"),
    ],
    tests: ["eu", "lip"],
    method: "POS",
  });
  done(v2, {
    rxMethod: "POS",
    labMethod: "Online",
    results: [
      { value: "Na 139, K 4.1, Urea 5.2, Cr 92", flag: "Normal", comment: "" },
      { value: "Total chol. 6.1", flag: "High", comment: "Raised LDL" },
    ],
  });
  const v3 = visit({
    p: P[0],
    daysAgo: 120,
    doc: D2,
    notes: NOTES.uti,
    rx: [rx("ciprofloxacin", 10, "500mg", "Twice daily", "5 days")],
    tests: ["ua"],
  });
  done(v3, {
    results: [
      { value: "Leucocytes ++, Nitrites +", flag: "Abnormal", comment: "Consistent with UTI" },
    ],
  });
  const v4 = visit({
    p: P[3],
    daysAgo: 110,
    notes: NOTES.dm,
    rx: [rx("metformin", 60, "500mg", "Twice daily", "30 days")],
    tests: ["fbs", "lip"],
    method: "Online",
  });
  done(v4, {
    rxMethod: "Online",
    labMethod: "Online",
    results: [
      { value: "8.4", flag: "High", comment: "" },
      { value: "Total chol. 5.0", flag: "Normal", comment: "" },
    ],
  });
  const v5 = visit({
    p: P[4],
    doc: D3,
    daysAgo: 95,
    notes: NOTES.urti,
    rx: [
      rx("paracetamol", 15, "500mg", "Three times daily", "5 days"),
      rx("vitamin", 30, "100mg", "Once daily", "30 days"),
    ],
  });
  done(v5, {});
  const v6 = visit({
    p: P[5],
    daysAgo: 85,
    type: "specialist",
    notes: NOTES.gastritis,
    rx: [rx("omeprazole", 28, "20mg", "Twice daily", "14 days")],
  });
  done(v6, { rxMethod: "Bank transfer" });
  const v7 = visit({
    p: P[6],
    daysAgo: 75,
    doc: D2,
    notes: NOTES.typhoid,
    rx: [rx("ciprofloxacin", 14, "500mg", "Twice daily", "7 days")],
    tests: ["wdl", "fbc"],
  });
  done(v7, {
    results: [
      { value: "O 1:160, H 1:80", flag: "High", comment: "" },
      { value: "WBC 4.2, Hb 12.8", flag: "Normal", comment: "" },
    ],
  });
  const v8 = visit({
    p: P[1],
    daysAgo: 60,
    type: "followup",
    notes: {
      ...NOTES.htn,
      complaint: "Follow-up: blood pressure",
      diagnosis: "Essential hypertension, improving",
    },
    rx: [
      rx("amlodipine", 30, "5mg", "Once daily", "30 days"),
      rx("lisinopril", 30, "10mg", "Once daily", "30 days"),
    ],
  });
  done(v8, { rxMethod: "POS" });
  const v9 = visit({ p: P[7], daysAgo: 55, notes: NOTES.checkup, tests: ["fbc", "ua", "hbs"] });
  done(v9, {
    results: [
      { value: "Within normal limits", flag: "Normal" },
      { value: "Negative", flag: "Normal" },
      { value: "AA", flag: "Normal" },
    ],
  });
  const v10 = visit({
    p: P[8],
    daysAgo: 45,
    type: "specialist",
    notes: NOTES.asthma,
    rx: [
      rx("salbutamol", 1, "2 puffs", "As needed", "30 days"),
      rx("loratadine", 14, "10mg", "Once daily", "14 days"),
    ],
  });
  done(v10, { rxMethod: "Online" });
  const v11 = visit({
    p: P[0],
    daysAgo: 30,
    type: "followup",
    doc: D1,
    notes: {
      ...NOTES.malaria,
      complaint: "Follow-up after malaria; still tired",
      diagnosis: "Iron deficiency anaemia",
    },
    rx: [rx("ferrous", 60, "200mg", "Twice daily", "30 days")],
    tests: ["hb"],
  });
  done(v11, { results: [{ value: "11.9", flag: "Low", comment: "Improving" }] });
  const v12 = visit({
    p: P[9],
    daysAgo: 20,
    doc: D2,
    notes: NOTES.malaria,
    rx: [rx("artemether/lumefantrine", 1, "4 tablets", "Twice daily", "3 days")],
    tests: ["mp"],
  });
  done(v12, { results: [{ value: "Seen (+)", flag: "Abnormal", comment: "" }] });
  const v13 = visit({
    p: P[3],
    daysAgo: 12,
    type: "followup",
    notes: {
      ...NOTES.dm,
      complaint: "Diabetes review",
      diagnosis: "Type 2 diabetes, improving on metformin",
    },
    tests: ["fbs"],
  });
  done(v13, {
    labMethod: "Online",
    results: [{ value: "6.3", flag: "High", comment: "Better than last time" }],
  });

  // ----- Yesterday: substitution waiting for the doctor; partially fulfilled prescription -----
  const v14 = visit({
    p: P[8],
    daysAgo: 1,
    hh: 11,
    type: "followup",
    notes: { ...NOTES.htn, diagnosis: "Hypertension, new diagnosis" },
    rx: [
      rx("lisinopril", 30, "10mg", "Once daily", "30 days"),
      rx("paracetamol", 10, "500mg", "When needed", "5 days"),
    ],
  });
  when(at(1, 13, 10));
  as(PH);
  C.proposeSubstitute(
    v14.pharmacyTaskId!,
    0,
    DG.amlodipine,
    "Only 18 tablets of lisinopril left. Amlodipine 5mg is in stock.",
  );
  const v15 = visit({
    p: P[10],
    daysAgo: 1,
    hh: 14,
    doc: D2,
    notes: {
      complaint: "Tiredness and dizziness",
      history: "Heavy periods for 3 months.",
      exam: "Pale conjunctivae.",
      diagnosis: "Anaemia, likely iron deficiency",
      notes: "Start iron and folic acid.",
    },
    rx: [
      rx("ferrous", 60, "200mg", "Twice daily", "30 days"),
      rx("folic", 30, "5mg", "Once daily", "30 days"),
    ],
  });
  when(at(1, 15, 20));
  as(REC);
  pay(C.pharmTask(v15.pharmacyTaskId!).billId!, "Cash");
  when(at(1, 15, 40));
  as(PH);
  C.dispense(v15.pharmacyTaskId!, { 0: 60 });

  // ----- Today -----
  const s = (min: number) => when(ago(min));
  // completed today with unpaid prescription and lab
  s(240);
  as(REC);
  const c7 = C.bookConsultation(P[11].id, "specialist", D1);
  s(235);
  pay(c7.billId!, "POS");
  s(225);
  as(D1);
  C.startConsultation(c7.id);
  s(200);
  C.completeConsultation(
    c7.id,
    {
      vitals: VITALS(7),
      ...NOTES.htn,
      complaint: "Headaches and blurred vision",
      diagnosis: "Hypertension with headache",
    },
    {
      prescription: [
        rx("amlodipine", 30, "5mg", "Once daily", "30 days"),
        rx("paracetamol", 10, "1g", "When needed", "5 days"),
      ],
      tests: ["eu", "lip", "ua"],
    },
  );
  // completed today, both paid; lab ready, pharmacy ready to dispense
  s(210);
  as(REC);
  const c8 = C.bookConsultation(P[2].id, "general", D2);
  s(205);
  pay(c8.billId!, "Cash");
  s(190);
  as(D2);
  C.startConsultation(c8.id);
  s(170);
  C.completeConsultation(
    c8.id,
    { vitals: VITALS(8), ...NOTES.uti },
    { prescription: [rx("ciprofloxacin", 10, "500mg", "Twice daily", "5 days")], tests: ["ua"] },
  );
  s(160);
  as(REC);
  pay(C.pharmTask(c8.pharmacyTaskId!).billId!, "Online");
  s(158);
  pay(C.labTask(c8.labTaskId!).billId!, "Cash");
  // lab processing for Chinwe (one result in)
  s(180);
  as(REC);
  const c9 = C.bookConsultation(P[0].id, "followup", D1);
  s(176);
  pay(c9.billId!, "Cash");
  s(165);
  as(D1);
  C.startConsultation(c9.id);
  s(150);
  C.completeConsultation(
    c9.id,
    { vitals: VITALS(9), ...NOTES.typhoid },
    { prescription: [], tests: ["wdl", "fbc", "mp"] },
  );
  s(140);
  as(REC);
  pay(C.labTask(c9.labTaskId!).billId!, "POS");
  s(120);
  as(LAB);
  C.startLab(c9.labTaskId!);
  s(90);
  C.enterResult(c9.labTaskId!, 2, { value: "Not seen", flag: "Normal", comment: "" });
  // completed lab today with a cancelled X-ray (refund requested)
  s(300);
  as(REC);
  const c10 = C.bookConsultation(P[5].id, "general", D2);
  s(296);
  pay(c10.billId!, "Cash");
  s(285);
  as(D2);
  C.startConsultation(c10.id);
  s(270);
  C.completeConsultation(
    c10.id,
    {
      vitals: VITALS(10),
      ...NOTES.urti,
      complaint: "Persistent cough for 3 weeks",
      diagnosis: "Lower respiratory tract infection",
    },
    {
      prescription: [rx("amoxicillin", 21, "500mg", "Three times daily", "7 days")],
      tests: ["fbc", "cxr"],
    },
  );
  s(262);
  as(REC);
  pay(C.labTask(c10.labTaskId!).billId!, "Bank transfer");
  pay(C.pharmTask(c10.pharmacyTaskId!).billId!, "Cash");
  s(250);
  as(PH);
  C.dispense(c10.pharmacyTaskId!, { 0: 21 });
  s(240);
  as(LAB);
  C.startLab(c10.labTaskId!);
  s(200);
  C.enterResult(c10.labTaskId!, 0, {
    value: "WBC 13.4, Neut 78%",
    flag: "High",
    comment: "Neutrophilia",
  });
  s(195);
  C.cancelTest(c10.labTaskId!, 1, "X-ray machine under repair today", "refund");
  s(190);
  C.completeLab(c10.labTaskId!);
  // pharmacy bill partly paid
  s(130);
  as(REC);
  const c11 = C.bookConsultation(P[9].id, "general", D1);
  s(128);
  pay(c11.billId!, "Cash");
  s(120);
  as(D1);
  C.startConsultation(c11.id);
  s(100);
  C.completeConsultation(
    c11.id,
    { vitals: VITALS(11), ...NOTES.gastritis },
    {
      prescription: [
        rx("omeprazole", 28, "20mg", "Twice daily", "14 days"),
        rx("benylin", 1, "10ml", "Three times daily", "5 days"),
      ],
    },
  );
  s(90);
  as(REC);
  pay(C.pharmTask(c11.pharmacyTaskId!).billId!, "Cash", 1000);

  // queue: one in progress, three waiting, one awaiting payment
  s(70);
  as(REC);
  const q1 = C.bookConsultation(P[4].id, "general", D1);
  s(66);
  pay(q1.billId!, "Cash");
  s(50);
  as(D1);
  C.startConsultation(q1.id);
  C.saveConsultation(q1.id, {
    vitals: { bp: "118/76", temp: "38.4", pulse: 104, weight: 38 },
    complaint: "Fever and vomiting since yesterday",
  });
  s(55);
  as(REC);
  const q2 = C.bookConsultation(P[6].id, "general", D1);
  s(52);
  pay(q2.billId!, "Online");
  s(40);
  const q3 = C.bookConsultation(P[1].id, "followup", null);
  s(38);
  pay(q3.billId!, "POS");
  s(25);
  const q4 = C.bookConsultation(P[12].id, "specialist", D2);
  s(22);
  pay(q4.billId!, "Cash");
  s(12);
  C.bookConsultation(P[7].id, "general", null);
  s(8);
  as(REC);
  newPatient(H1, REC, 13, PEOPLE[13], 0, null);
  S.patients.find((x) => x.name === "Chukwuemeka Eze")!.createdAt = ago(8).toISOString();

  /* ---------- The other two hospitals (lighter activity) ---------- */
  const CP = [
    "Aliyu Bello",
    "Grace Ochai",
    "Emmanuel Tanko",
    "Rukayat Saliu",
    "Victor Ugwu",
    "Amina Idris",
  ].map((n, i) =>
    newPatient(
      H2,
      C_REC,
      20 + i,
      [n, i % 2 ? "Female" : "Male", `19${70 + i * 4}-0${(i % 9) + 1}-1${i}`, "O+", "AA", [], null],
      200 - i * 30,
      i % 2 ? "Online" : "Cash",
    ),
  );
  CP.slice(0, 4).forEach((p, i) => {
    const c = visit({
      h: H2,
      rec: C_REC,
      doc: C_D1,
      p,
      daysAgo: 150 - i * 30,
      notes: [NOTES.malaria, NOTES.urti, NOTES.htn, NOTES.checkup][i],
      rx:
        i < 3
          ? [
              {
                drugId: S.drugs.find(
                  (d) => d.hospitalId === H2 && d.name.startsWith("Paracetamol"),
                )!.id,
                qty: 12,
                dose: "1g",
                freq: "Three times daily",
                duration: "4 days",
              },
            ]
          : [],
    });
    if (c.pharmacyTaskId) {
      const t = C.pharmTask(c.pharmacyTaskId);
      when(new Date(new Date(c.completedAt!).getTime() + 1800000));
      as(C_REC);
      pay(t.billId!, "Cash");
      as(C_PH);
      C.dispense(t.id, { 0: 12 });
    }
  });
  const LP = ["Ibiere Jack", "Kelechi Nwachukwu", "Doris Briggs", "Sunday Ekpo"].map((n, i) =>
    newPatient(
      H3,
      L_REC,
      40 + i,
      [n, i % 2 ? "Male" : "Female", `198${i}-1${i % 2}-0${i + 1}`, "A+", "AA", [], null],
      120 - i * 25,
      "Cash",
    ),
  );
  LP.slice(0, 2).forEach((p, i) =>
    visit({
      h: H3,
      rec: L_REC,
      doc: L_D1,
      p,
      daysAgo: 90 - i * 40,
      notes: [NOTES.urti, NOTES.malaria][i],
    }),
  );
  // steady recent activity for the two smaller hospitals
  const notesCycle = [
    NOTES.malaria,
    NOTES.urti,
    NOTES.htn,
    NOTES.checkup,
    NOTES.uti,
    NOTES.gastritis,
  ];
  const CP2 = [
    "Yemisi Akande",
    "Ifeanyi Obi",
    "Zara Abubakar",
    "Joseph Danladi",
    "Nkechi Umeh",
    "Bala Garba",
    "Comfort Ayuba",
    "Uche Nwafor",
  ].map((n, i) =>
    newPatient(
      H2,
      C_REC,
      60 + i,
      [
        n,
        i % 2 ? "Male" : "Female",
        `19${78 + i}-0${(i % 9) + 1}-2${i % 8}`,
        ["O+", "A+", "B+", "AB+"][i % 4],
        "AA",
        [],
        null,
      ],
      75 - i * 9,
      i % 3 ? "Cash" : "Online",
    ),
  );
  [...CP, ...CP2].forEach((p, i) => {
    [70 - i * 4, 34 - i * 2, 12 - (i % 10)]
      .filter((d) => d >= 1)
      .forEach((d, k) => {
        if (C.day(at(d)) < C.day(new Date(p.registeredAt!))) return;
        visit({
          h: H2,
          rec: C_REC,
          doc: C_D1,
          p,
          daysAgo: d,
          hh: 9 + ((i + k) % 6),
          type: k === 1 && i % 3 === 0 ? "specialist" : "general",
          method: (i + k) % 3 ? "Cash" : "Online",
          notes: notesCycle[(i + k) % 6],
        });
      });
  });
  const LP2 = ["Tamuno George", "Preye Ebi", "Ngozi Wokoma", "Sotonye Harry", "Ebi Tonye"].map(
    (n, i) =>
      newPatient(
        H3,
        L_REC,
        80 + i,
        [n, i % 2 ? "Male" : "Female", `198${i + 3}-0${i + 2}-1${i}`, "O+", "AA", [], null],
        50 - i * 8,
        "Cash",
      ),
  );
  [...LP, ...LP2].forEach((p, i) =>
    [44 - i * 3, 20 - i, 6 - (i % 5)]
      .filter((d) => d >= 1)
      .forEach((d, k) => {
        if (C.day(at(d)) < C.day(new Date(p.registeredAt!))) return;
        visit({
          h: H3,
          rec: L_REC,
          doc: L_D1,
          p,
          daysAgo: d,
          hh: 10 + ((i + k) % 5),
          method: k % 2 ? "Online" : "Cash",
          notes: notesCycle[(i + k + 2) % 6],
        });
      }),
  );

  /* ---------- Roster (this week and last week) ---------- */
  C.seedTools.setClock(null);
  const mondayOf = (d: Date) => {
    const x = new Date(d);
    const k = (x.getDay() + 6) % 7;
    x.setDate(x.getDate() - k);
    x.setHours(0, 0, 0, 0);
    return x;
  };
  const thisMon = mondayOf(new Date(NOW));
  const pattern: Record<string, string> = {
    [REC]: "MMMMMOO",
    [REC2]: "AAAAAMO",
    [D1]: "MMMMOOO",
    [D2]: "AAAMMMO",
    [D3]: "OMMAAOM",
    [PH]: "MMMMMOO",
    [PH2]: "AAANNOO",
    [LAB]: "MMMMAOO",
    [ACC]: "MMMMMOO",
    [ADMIN]: "MMMMMOO",
  };
  // shift times: the standard bands, with office hours for admin and finance and a later start for one doctor
  const TIMES: Record<string, [string, string]> = {
    M: ["07:00", "15:00"],
    A: ["15:00", "23:00"],
    N: ["23:00", "07:00"],
  };
  const OWN: Record<string, Record<string, [string, string]>> = {
    [ADMIN]: { M: ["08:00", "17:00"] },
    [ACC]: { M: ["08:00", "17:00"] },
    [D1]: { M: ["08:00", "16:00"] },
    [LAB]: { A: ["12:00", "20:00"] },
  };
  const T = (id: string, code: string) => {
    const [start, end] = OWN[id]?.[code] || TIMES[code];
    return { start, end };
  };
  const R: TMState["roster"][string] = (S.roster[H1] = {});
  [-7, 0].forEach((offset) => {
    for (let i = 0; i < 7; i++) {
      const d = new Date(thisMon);
      d.setDate(d.getDate() + offset + i);
      R[C.day(d)] = {};
      Object.entries(pattern).forEach(([id, pat]) => {
        if (pat[i] && pat[i] !== "O") R[C.day(d)][id] = T(id, pat[i]);
      });
    }
  });
  // one rest clash this week so the warning shows: night then morning
  const wed = new Date(thisMon);
  wed.setDate(wed.getDate() + 2);
  const thu = new Date(thisMon);
  thu.setDate(thu.getDate() + 3);
  R[C.day(wed)][PH2] = T(PH2, "N");
  R[C.day(thu)][PH2] = T(PH2, "M");

  // stock as it stands today (the seeded dispensing above drew from a buffer)
  (
    [
      [H1, DRUGS, 1],
      [H2, DRUGS.slice(0, 12), 0.6],
      [H3, DRUGS.slice(0, 8), 0.4],
    ] as [string, DrugRow[], number][]
  ).forEach(([h, list, f]) =>
    list.forEach(([name, , , , qty]) => {
      const d = S.drugs.find((x) => x.hospitalId === h && x.name === name);
      if (d) d.qty = Math.round(qty * f);
    }),
  );
  S.notifications = S.notifications.filter((n) => !/is low:/.test(n.text));
  // staff next of kin and personal details
  const KIN = [
    "Chiamaka",
    "Olumide",
    "Ifeanyi",
    "Funke",
    "Musa",
    "Blessing",
    "Tobi",
    "Halima",
    "Emeka",
    "Ngozi",
    "Kunle",
    "Amina",
  ];
  S.staff.forEach((st, i) => {
    const last = st.name
      .replace(/^Dr\. /, "")
      .split(" ")
      .pop();
    const rel = ["Spouse", "Sibling", "Parent", "Spouse"][i % 4];
    st.nok = {
      name: `${KIN[i % KIN.length]} ${last}`,
      relationship: rel,
      phone: `0${[803, 806, 813, 816, 705][i % 5]} ${300 + i * 17} ${5100 + i * 37}`,
      email: "",
      address: "",
    };
    st.dob = st.dob || `19${78 + (i % 18)}-0${(i % 9) + 1}-1${i % 9}`;
    st.address =
      st.address ||
      `${12 + i * 5} ${["Ogunlana Drive, Surulere", "Bode Thomas Street, Surulere", "Admiralty Way, Lekki", "Allen Avenue, Ikeja", "Wuse 2, Abuja", "GRA Phase 2, Port Harcourt"][i % 6]}`;
  });
  // patient photos, and two suspended records so the status filter has something to show
  S.patients.forEach((p, i) => {
    p.photo = portrait(i * 7 + p.name.length, p.sex);
  });
  // staff and T-Medical admins get portraits too (sex guessed from the name where it isn't recorded)
  const FEMALE =
    /^(Grace|Ifeoma|Bisi|Ngozi|Zainab|Aisha|Halima|Ruth|Blessing|Ebiere|Chiamaka|Ruth|Temitope)/;
  S.staff.forEach((st, i) => {
    st.photo = portrait(
      i * 5 + 3 + st.name.length,
      st.sex || (FEMALE.test(st.name.replace(/^Dr\. /, "")) ? "Female" : "Male"),
    );
  });
  S.superAdmins.forEach((u, i) => {
    u.photo = portrait(i * 11 + 2, FEMALE.test(u.name) ? "Female" : "Male");
  });
  [
    S.patients.find((p) => p.hospitalId === H1 && p.name === "Daniel Ekong"),
    S.patients.find((p) => p.hospitalId === H2 && p.name === "Bala Garba"),
  ].forEach((p) => {
    if (p) {
      p.status = "Suspended";
      p.suspendedReason = "Duplicate record under review";
    }
  });
  C.seedTools.setClock(null);
  C.seedTools.actAs(null);
  // seeding notifications go to real users; mark old ones read
  S.notifications.forEach((n) => {
    if (new Date(n.at) < new Date(NOW - 6 * 3600000)) n.read = true;
  });
}
