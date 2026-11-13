package com.persona.keyboard.dictionary

/**
 * Words people type on purpose that a book dictionary doesn't know: chat slang, romanised Hindi,
 * names, places, brands and acronyms. Autocorrect never rewrites these. Capitalised entries are
 * also offered in their proper form ("rahul" suggests "Rahul").
 */
internal object ChatWords {
    private const val SLANG = """
        lol lmao lmfao rofl omg omfg btw idk idc tbh imo imho brb ttyl thx thnx tnx pls plz plss u ur r k kk ok okk okay
        yup yep nope yeah yea ya yaa nah bro bruh bruv sis dude gonna wanna gotta kinda sorta dunno lemme gimme
        cuz coz bcoz bcz becoz tho thru luv fav pic pics vid vids msg msgs dm dms omw rn af fr ngl smh tf wtf wth hmm umm
        uh ugh aww yay woah whoa oops ouch haha hehe hihi lolz xoxo bday congrats gm gn tc hru wbu hbu nvm ikr ily
        ilu ofc obv obvi sry srry tysm ty thnks np yw gg wp asap fyi diy faq app apps wifi online offline email emails
        selfie selfies emoji emojis gif gifs meme memes vibe vibes vibing sus lit fam bae goat slay cringe lowkey highkey
        yeet simp stan flex ghosted salty savage woke noob legit bestie besties rizz mid cap nocap bet fire lit
        gud gd nyc gr8 b4 l8r 2day 2moro 2nite tmrw tmr tmw tomo tom tonite nite abt bt nt hv frm wid wth wht tht dat dis
        dem da ppl plis bbl gtg g2g ttys hmu wyd wya lmk idgaf stfu jk jks irl dw ikr imy ilysm bff bf gf ex hubby wifey
        bby babe baby babes sweetie cutie hun hon xo xx xd uwu owo pov fomo yolo tldr tl dr aka etc eg ie vs ft
        ok okie okies okey alright alrighty yess yesss yass yasss noo nooo nah nahh hii hiii heyy heyyy hello helloo
        byee byeee soo sooo sooooo pleasee pleaseee thankss thanku thankyou tq tqsm welcom wlcm gudnight goodnight
        goodmorning gudmorning sup wassup whatsup wazzup yo hey hiya howdy cya seeya laters l8 gotcha kk kkk hmmmm
        lmaoo loll lolll hahaha hahahaha hehehe ahaha lololol omgg omggg ughh awww yayy yayyy wow woww wowww damnn
        chill chillin chilling hangout lowkey vibey bougie boujee basic extra shook snatched thirsty triggered
        binge bingeing blog vlog vlogs vlogger podcast livestream stream streamer hashtag username login logout signup
        signin wifi hotspot bluetooth usb hdmi pdf jpg jpeg png mp3 mp4 url api ui ux ai ml sdk ide cli gui os ios pc cpu gpu
        ram ssd hdd gb mb kb tb kg km cm mm ml mg hr hrs min mins sec secs am pm ist utc gmt est pst rs inr usd eur
        lakh lakhs crore crores k
    """

    private const val HINGLISH = """
        kya kyaa hai hain h hoon hun hu ho hota hoti hote hona hoga hogi honge hua hui hue tha thi the nahi nahin nhi nai na
        haan han haa ha ji jee acha accha achha achchha achi achhi acche achhe theek thik thek bhai bhaiya bhaiyya behen
        didi di yaar yar dost kaise kaisa kaisi kaha kahan kahaan kab kyu kyun kyon kyunki kyuki kaun kon kisne kisko kiska
        kiski kiske kitna kitni kitne kidhar idhar udhar yaha yahan yahaan waha wahan wahaan vaha vahan mujhe mujhko mujhse
        mera meri mere tum tumhe tumko tumhara tumhari tumhare tumse tu tera teri tere tujhe tujhko tujhse aap aapka aapki
        aapke aapko aapse hum humara humari humare humko humse hame hamein main mai mein me maine apna apni apne ap
        woh wo voh vo ye yeh yahi wahi vahi us usne usko uska uski uske usse un unka unki unke unko unse unhe unhone is isne
        isko iska iski iske isse in inka inki inke inko inse inhe inhone aur or ya lekin par magar phir fir firse phirse
        to toh bhi hi abhi abi kabhi tabhi sabhi jab tab ab kal aaj parso subah shaam sham raat din dopahar
        raha rahi rahe rha rhi rhe karo kar karna karne karni karta karti karte karu karun karunga karungi karenge karega
        karegi kiya kiye ki kr krna krne krta krti krte kro krdo kardo karde krde gaya gayi gaye gya gyi gye jana jaana
        jao jaa ja jaunga jaungi jayega jayegi jayenge aana aao aa aaya aayi aaye aaunga aaungi aayega aayegi aajao aaja
        bahut bohot bhot bahot boht thoda thodi thode zyada jyada kam sab sabko sabse kuch kuchh kuchbhi koi kisi kya
        matlab mtlb samajh samjha samjhi samjhe samjho samajhna pata pta chal chalo chalte chalna chale chalega dekh dekho
        dekha dekhi dekhe dekhna dekhte bol bolo bola boli bole bolna bolte bata batao bataya batana btao sun suno suna
        suni sune sunna khana khaana khaya khayi khao khalo pani paani chai roti dal chawal sabzi ghar kaam kam paisa paise
        pyaar pyar dil zindagi jindagi shukriya dhanyavad dhanyawad namaste namaskar pranam arre arey are oye oyee abe
        mummy mumma maa papa pitaji mataji beta beti bacha bachi bache bachcha sahi galat pakka bilkul shayad zaroor jarur
        zarur jaroor wapas vapas jaldi jldi der baad bad pehle pahle saath sath liye lie wala wali wale vala vali vale
        agar jaise jaisa jaisi waise waisa vaise aise aisa aisi itna itni itne utna jitna
        mat mil milna milte milenge mila mili mile milo lena lelo liya li le lo dena dedo diya di de do rakh rakho rakha
        rakhna baith baitho baitha ruk ruko ruka rukna so sona soja sojao utho utha uthna likh likho likha likhna padh padho
        padha padhna samay time waqt wakt jagah jgh log logo logon admi aadmi aurat ladka ladki ladke ladkiyan bache
        accha bura buri bure chota choti chote chhota bada badi bade lamba lambi naya nayi naye purana purani purane
        sundar khubsurat pyara pyari pyare mast badiya badhiya zabardast jabardast kamaal gazab bekar bakwas faltu
        khush dukhi udas gussa naraz pareshan tension thak thaka thaki neend bhook bhukh pyaas dard bimar tabiyat
        haal hal halchal kaisa chal sab badhiya thik thak mazaa maza mast majaa
        ek do teen char paanch chhe saat aath nau das bees pachas sau hazar hazaar
        haina hena hai na nahi to nhi to kyuki isliye isiliye tabhi warna varna nahi toh phirbhi fir bhi waise bhi
        shaadi shadi dulha dulhan rishta rishte parivar family dosti yaari bhabhi bhabi chacha chachi mama mami nana nani
        dada dadi tau tai bua fufa jiju saali devar nanad sasur saas
        bhagwan ram ramji krishna shiv ganesh mata devi puja pooja mandir aarti prasad jai jay shri shree om
        diwali deepavali holi eid rakhi rakshabandhan navratri dussehra dasara pongal onam ugadi sankranti lohri baisakhi
        garba dandiya mehndi sangeet haldi baraat
        sir madam mam saab sahab sahib ji bhaisaab bhaisahab uncle aunty auntie
        paneer biryani dosa idli vada sambar chutney paratha naan samosa pakora chaat pani puri panipuri golgappa vadapav
        pav bhaji pavbhaji maggi lassi kulfi jalebi gulab jamun rasgulla laddu ladoo barfi halwa kheer dahi ghee masala
        tandoori tikka kebab korma rajma chole poha upma khichdi thali
        auto rickshaw riksha gaadi gadi bike scooty metro
        jugaad timepass bindaas fundae funda pakau senti dhamaal jhakaas ekdum ekdam fatafat chalta
        yaaro yaaron bhailog bhaiyo doston
        haanji hanji nahiji theekhai thikhai achaji okji
        enna epdi seri illa nalla romba konjam aama appo ippo anna akka thambi machan machi da di pa ma
        enti ela avunu kadu ledu cheppu randi nenu nuvvu manchi chala
        yenu hege illa beku beda gottu gottilla banni hogi maadi swalpa guru maga yaake elli nanna ninna namma oota aitu
        sari howdu alva
        kay kasa ahe mala tula kuthe kiti bara chan nako
        kemon acho bhalo ami tumi korcho dada kothay
        kiddan tusi haal vadiya paji veere
    """

    private const val NAMES = """
        Aarav Aditya Aditi Ajay Akash Akshay Akhil Aman Amit Amita Amar Amrita Anand Ananya Anil Anita Anjali Ankit Ankita
        Ankur Anu Anuj Anurag Anusha Anushka Aparna Archana Arjun Arnav Arpit Arpita Arun Aruna Arvind Asha Ashish Ashok
        Ashwin Avinash Ayush Ayushi Bhavna Bhavana Bharat Bhaskar Chetan Chirag Daksh Deepa Deepak Deepika Dev Devika
        Dhruv Dinesh Divya Diya Gaurav Gayathri Gayatri Geeta Girish Gopal Govind Harini Harish Harsh Harsha Harshit
        Hemant Himanshu Isha Ishaan Ishan Ishita Jatin Jay Jaya Jayesh Jyoti Kajal Kamal Karan Karthik Kartik Kavita Kavya
        Keerthi Kiran Kishore Komal Krish Kriti Kunal Lakshmi Lavanya Lokesh Madhav Madhuri Mahesh Manish Manisha Manoj
        Mayank Meena Meera Megha Mohit Mohan Mukesh Naman Nandini Naresh Naveen Navya Neha Nidhi Nikhil Nikita Nisha Nitin
        Nitish Pallavi Pankaj Parth Pavan Pawan Payal Pooja Prachi Pradeep Prakash Pranav Prasad Prashant Prateek Pratik
        Praveen Preeti Priya Priyanka Puja Rachna Raghav Rahul Raj Raja Rajat Rajesh Rajiv Raju Rakesh Ramesh Ramya Rashmi
        Ravi Rekha Reena Riya Rishabh Rishi Ritika Ritu Rohan Rohit Ruchi Rupa Sachin Sagar Sahil Sai Sakshi Sameer
        Sandeep Sangeeta Sanjay Sanjana Sanket Santosh Sapna Sarika Satish Saurabh Seema Shalini Shankar Shashank Shikha
        Shilpa Shiva Shivam Shivani Shreya Shruti Shubham Shweta Siddharth Simran Sneha Sonali Sonam Sonia Soumya Sourav
        Srinivas Subham Sudha Suhas Sumit Sunil Sunita Suraj Suresh Surya Sushant Sushma Swati Tanvi Tanya Tarun Tejas
        Tushar Uday Uma Usha Vaibhav Vaishali Vaishnavi Vandana Varsha Varun Vidya Vijay Vikas Vikram Vinay Vineet Vinod
        Vipul Virat Vishal Vishnu Vivaan Vivek Yash Yogesh Zoya Aisha Ayesha Fatima Imran Irfan Salman Shahrukh Aamir Sana
        Zara Farhan Faisal Arif Asif Javed Kabir Rehan Sameer Zain Ali Khan Sharma Verma Gupta Singh Kumar Patel Shah
        Mehta Jain Agarwal Aggarwal Bansal Mittal Goyal Kapoor Khanna Malhotra Chopra Arora Bhatia Sethi Chauhan Yadav
        Reddy Rao Naidu Nair Menon Pillai Iyer Iyengar Krishnan Subramanian Raman Mishra Tiwari Pandey Dubey Shukla Trivedi
        Joshi Kulkarni Deshmukh Patil Pawar Jadhav Shinde Desai Banerjee Chatterjee Mukherjee Ghosh Bose Das Dutta Sen Roy
        Gill Sandhu Sidhu Dhillon Bajwa Thakur Rajput Rathore Shetty Hegde Gowda Naik Kamath Pai Fernandes Dsouza Pinto
        Modi Gandhi Nehru Ambani Adani Tata Birla Kohli Dhoni Tendulkar Rohit Bumrah Jadeja Pandya
    """

    private const val PLACES = """
        India Bharat Mumbai Delhi Bangalore Bengaluru Chennai Hyderabad Kolkata Pune Ahmedabad Jaipur Surat Lucknow Kanpur
        Nagpur Indore Bhopal Patna Vadodara Ludhiana Agra Nashik Faridabad Meerut Rajkot Varanasi Srinagar Amritsar
        Allahabad Prayagraj Ranchi Coimbatore Jabalpur Gwalior Vijayawada Jodhpur Madurai Raipur Kota Guwahati Chandigarh
        Mysore Mysuru Mangalore Mangaluru Kochi Thiruvananthapuram Trivandrum Visakhapatnam Vizag Noida Gurgaon Gurugram
        Ghaziabad Thane Navi Goa Shimla Manali Dehradun Rishikesh Haridwar Udaipur Ooty Munnar Darjeeling Leh Ladakh
        Kerala Karnataka Tamil Nadu Telangana Andhra Maharashtra Gujarat Rajasthan Punjab Haryana Bihar Jharkhand Odisha
        Assam Kashmir Uttarakhand Himachal Sikkim Manipur Meghalaya Tripura Mizoram Nagaland Arunachal Pradesh Uttar Madhya
        Chhattisgarh Bengal Hubli Dharwad Belgaum Belagavi Udupi Manipal Tumkur Shimoga Davangere Bellary Whitefield
        Koramangala Indiranagar Jayanagar Marathahalli Hebbal Yelahanka Andheri Bandra Powai Dadar Borivali Juhu Worli
        America Canada Australia England London Dubai Singapore Europe Asia Africa China Japan Germany France Italy Spain
        Russia Brazil Mexico Pakistan Bangladesh Nepal Bhutan Lanka Thailand Malaysia Indonesia Korea Qatar Saudi Kuwait
        Oman Bahrain Paris Tokyo Sydney Toronto Chicago Boston Texas California Florida Seattle Vegas Berlin Rome Bali
    """

    private const val BRANDS = """
        WhatsApp Instagram Insta Facebook YouTube Google Gmail Netflix Spotify Uber Ola Jio Airtel Vodafone BSNL UPI GPay
        PhonePe Paytm Zomato Swiggy Flipkart Amazon Myntra Meesho Blinkit Zepto Dunzo Rapido CRED Groww Zerodha Upstox
        Razorpay Infosys Wipro TCS HCL Accenture Cognizant Capgemini Deloitte Microsoft Apple Samsung Xiaomi OnePlus Realme
        Vivo Oppo Redmi Poco Nokia Motorola Sony Dell Lenovo Asus Acer iPhone iPad MacBook Android Windows Linux ChatGPT
        Gemini Claude OpenAI Copilot LinkedIn Telegram Snapchat TikTok Reddit Twitter Discord Pinterest GitHub Figma Notion
        Slack Zoom Canva Excel PowerPoint Outlook Teams Skype Chrome Firefox Safari Tesla Toyota Honda Hyundai Maruti
        Suzuki Mahindra Kia BMW Audi Mercedes Royal Enfield Bajaj Hero TVS Yamaha Nike Adidas Puma Zara Starbucks
        McDonalds KFC Dominos Subway Pepsi Coca Cola Maggi Amul Nestle Cadbury Hotstar Disney Prime IPL BCCI ICC FIFA
        NASA ISRO HDFC ICICI SBI Axis Kotak IRCTC Aadhaar PAN GST OTP ATM EMI KYC IFSC NEFT RTGS IMPS IIT IIM NIT AIIMS
        UPSC SSC JEE NEET CBSE ICSE CEO CTO CFO COO HR MBA BTech MTech BSc MSc BCom BBA PhD USA UK UAE EU UN
        Bollywood Tollywood Kollywood Sandalwood Hollywood Marvel Pokemon PUBG BGMI Minecraft Fortnite Valorant
        Monday Tuesday Wednesday Thursday Friday Saturday Sunday January February April June July August September
        October November December Christmas Diwali Holi Eid Ramadan Ramzan Navratri Pongal Onam English Hindi Kannada
        Tamil Telugu Malayalam Marathi Gujarati Punjabi Bengali Urdu Sanskrit Indian American British Chinese Japanese
    """

    /** lower-case word -> the form to display (same string for ordinary words). */
    val display: Map<String, String> by lazy {
        val out = HashMap<String, String>(4096)
        fun add(block: String, proper: Boolean) = block.split(Regex("\\s+")).forEach { w ->
            if (w.isEmpty()) return@forEach
            val lw = w.lowercase()
            // The first list a word appears in wins, so slang keeps "ok" lower-case and names are capitalised.
            if (lw !in out) out[lw] = if (proper) w else lw
        }
        add(SLANG, false)
        add(HINGLISH, false)
        add(NAMES, true)
        add(PLACES, true)
        add(BRANDS, true)
        out
    }

    operator fun contains(word: String) = display.containsKey(word)

    /** Slang and romanised words that are always typed as they are. */
    fun isCasual(lower: String) = display[lower] == lower

    /** Proper spelling of a name or brand ("iphone" -> "iPhone"), or null for ordinary words. */
    fun properForm(lower: String): String? = display[lower]?.takeIf { it != lower }
}
