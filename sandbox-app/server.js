require('dotenv').config();

const express = require('express');
const session = require('express-session');
const nodemailer = require('nodemailer');
const crypto = require('crypto');
const path = require('path');

const app = express();
const PORT = process.env.PORT || 4000;

// --------------------------------------------------------------------
// In-memory catalog. Deterministic on purpose: the "positive" e2e
// scenario always finds this in-stock item; the "negative" out-of-stock
// scenario always finds the other one.
// --------------------------------------------------------------------
const CATALOG = [
    { id: 'P100', name: 'boAt Rockerz 255 Pro+ Bluetooth Headset', price: 1499, inStock: true },
    { id: 'P200', name: 'Discontinued Test SKU 000000', price: 999, inStock: false },
];

const VALID_TEST_CARD = '4111111111111111';

app.set('view engine', 'ejs');
app.set('views', path.join(__dirname, 'views'));
app.use(express.urlencoded({ extended: true }));
app.use(express.static(path.join(__dirname, 'public')));
app.use(session({
    secret: process.env.SESSION_SECRET || 'sandbox-dev-secret',
    resave: false,
    saveUninitialized: true,
    // In-memory store is fine: this is a single-user local sandbox for test automation,
    // not a production session store.
}));

function cartTotal(cart) {
    return cart.reduce((sum, item) => sum + item.price * item.qty, 0);
}

function requireLogin(req, res, next) {
    if (!req.session.loggedIn) {
        return res.redirect('/login');
    }
    next();
}

// ---------------------------------------------------------------------
// Login (OTP)
// ---------------------------------------------------------------------
app.get('/login', (req, res) => {
    res.render('login', {
        otpRequested: !!req.session.otpRequested,
        loginError: !!req.session.loginError,
    });
    req.session.loginError = false;
});

app.post('/login/request-otp', async (req, res) => {
    const identifier = req.body.identifier || '';
    const otp = String(crypto.randomInt(100000, 999999));

    req.session.identifier = identifier;
    req.session.otp = otp;
    req.session.otpExpiry = Date.now() + 5 * 60 * 1000;
    req.session.otpRequested = true;

    try {
        await sendOtpEmail(otp);
        console.log(`[sandbox] OTP ${otp} emailed for identifier ${identifier}`);
    } catch (err) {
        console.error('[sandbox] Failed to send OTP email:', err.message);
    }

    res.redirect('/login');
});

app.post('/login/verify-otp', (req, res) => {
    const submitted = req.body.otp || '';
    const valid = req.session.otp && submitted === req.session.otp && Date.now() < req.session.otpExpiry;

    if (valid) {
        req.session.loggedIn = true;
        req.session.loginError = false;
        return res.redirect('/search');
    }

    req.session.loginError = true;
    res.redirect('/login');
});

// ---------------------------------------------------------------------
// Product search / detail / add-to-cart
// ---------------------------------------------------------------------
app.get('/search', requireLogin, (req, res) => {
    const q = (req.query.q || '').toLowerCase();
    const matches = q ? CATALOG.filter((p) => p.name.toLowerCase().includes(q)) : [];
    res.render('search', { identifier: req.session.identifier, cartCount: cartCount(req), query: req.query.q || '', matches });
});

app.get('/product/:id', requireLogin, (req, res) => {
    const product = CATALOG.find((p) => p.id === req.params.id);
    if (!product) {
        return res.status(404).send('Product not found');
    }
    res.render('product', {
        identifier: req.session.identifier,
        cartCount: cartCount(req),
        product,
        added: req.query.added === '1',
    });
});

app.post('/product/:id/add-to-cart', requireLogin, (req, res) => {
    const product = CATALOG.find((p) => p.id === req.params.id);
    if (!product || !product.inStock) {
        return res.status(409).render('product', {
            identifier: req.session.identifier,
            cartCount: cartCount(req),
            product: product || { id: req.params.id, name: 'Unknown', price: 0, inStock: false },
            added: false,
        });
    }

    req.session.cart = req.session.cart || [];
    const existing = req.session.cart.find((i) => i.id === product.id);
    if (existing) {
        existing.qty += 1;
    } else {
        req.session.cart.push({ id: product.id, name: product.name, price: product.price, qty: 1 });
    }

    res.redirect(`/product/${product.id}?added=1`);
});

function cartCount(req) {
    return ((req.session.cart) || []).reduce((sum, i) => sum + i.qty, 0);
}

// ---------------------------------------------------------------------
// Cart
// ---------------------------------------------------------------------
app.get('/cart', requireLogin, (req, res) => {
    const cart = req.session.cart || [];
    res.render('cart', {
        identifier: req.session.identifier,
        cartCount: cartCount(req),
        cart,
        total: cartTotal(cart),
    });
});

app.post('/cart/place-order', requireLogin, (req, res) => {
    if (!req.session.cart || req.session.cart.length === 0) {
        return res.redirect('/cart');
    }
    req.session.checkoutStarted = true;
    res.redirect('/checkout');
});

// ---------------------------------------------------------------------
// Checkout (delivery address + order summary)
// ---------------------------------------------------------------------
app.get('/checkout', requireLogin, (req, res) => {
    if (!req.session.checkoutStarted) {
        return res.redirect('/cart');
    }
    const cart = req.session.cart || [];
    res.render('checkout', {
        identifier: req.session.identifier,
        cartCount: cartCount(req),
        addressSaved: !!req.session.addressSaved,
        address: req.session.address,
        addressError: false,
        total: cartTotal(cart),
        discount: 0,
    });
});

app.post('/checkout/address', requireLogin, (req, res) => {
    const { addressLine1, city, state, pincode } = req.body;
    const pincodeValid = /^\d{6}$/.test(pincode) && pincode !== '000000';

    if (!pincodeValid) {
        const cart = req.session.cart || [];
        return res.status(422).render('checkout', {
            identifier: req.session.identifier,
            cartCount: cartCount(req),
            addressSaved: false,
            address: null,
            addressError: true,
            total: cartTotal(cart),
            discount: 0,
        });
    }

    req.session.address = { addressLine1, city, state, pincode };
    req.session.addressSaved = true;
    res.redirect('/checkout');
});

// ---------------------------------------------------------------------
// Payment (dummy - always Flipkart's own test flow, no real gateway)
// ---------------------------------------------------------------------
app.get('/payment', requireLogin, (req, res) => {
    if (!req.session.addressSaved) {
        return res.redirect('/checkout');
    }
    const cart = req.session.cart || [];
    res.render('payment', {
        identifier: req.session.identifier,
        cartCount: cartCount(req),
        total: cartTotal(cart),
        paymentError: false,
    });
});

app.post('/payment/submit', requireLogin, (req, res) => {
    // Idempotency guard: a retry/duplicate submit after a successful payment
    // must never create a second order.
    if (req.session.order) {
        return res.redirect('/confirmation');
    }

    const { cardNumber } = req.body;
    const cart = req.session.cart || [];

    if (cardNumber !== VALID_TEST_CARD) {
        return res.status(402).render('payment', {
            identifier: req.session.identifier,
            cartCount: cartCount(req),
            total: cartTotal(cart),
            paymentError: true,
        });
    }

    const order = {
        id: 'OD' + crypto.randomInt(100000000, 999999999),
        status: 'Confirmed',
        amount: cartTotal(cart),
        timestamp: new Date().toISOString(),
        address: req.session.address,
    };
    req.session.order = order;
    req.session.cart = [];

    res.redirect('/confirmation');
});

// ---------------------------------------------------------------------
// Confirmation
// ---------------------------------------------------------------------
app.get('/confirmation', requireLogin, (req, res) => {
    if (!req.session.order) {
        return res.redirect('/login');
    }
    res.render('confirmation', {
        identifier: req.session.identifier,
        cartCount: 0,
        order: req.session.order,
    });
});

app.get('/', (req, res) => res.redirect('/login'));

// ---------------------------------------------------------------------
// OTP email delivery (real Gmail SMTP loopback: sandbox sends the email,
// GmailOtpReader's OAuth-readonly client reads it for real).
// ---------------------------------------------------------------------
async function sendOtpEmail(otp) {
    const account = process.env.GMAIL_ACCOUNT;
    const appPassword = process.env.GMAIL_APP_PASSWORD;

    if (!account || !appPassword) {
        throw new Error('GMAIL_ACCOUNT / GMAIL_APP_PASSWORD not set in sandbox-app/.env; OTP email not sent.');
    }

    const transporter = nodemailer.createTransport({
        service: 'gmail',
        auth: { user: account, pass: appPassword },
    });

    await transporter.sendMail({
        from: account,
        to: account,
        subject: 'Your Flipkart Sandbox OTP',
        text: `Your OTP for login is ${otp}. It is valid for 5 minutes.`,
    });
}

app.listen(PORT, () => {
    console.log(`Flipkart checkout sandbox running at http://localhost:${PORT}/login`);
});
